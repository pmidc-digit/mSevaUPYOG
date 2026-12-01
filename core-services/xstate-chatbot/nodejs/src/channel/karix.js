const config = require('../env-variables');
const fetch = require("node-fetch");
const axios = require('axios');
const FormData = require("form-data");
const uuid = require('uuid-random');
require('url-search-params-polyfill');

/*
 * Karix (Tanla) WhatsApp Business API channel provider.
 *
 * Implements the same interface as ValueFirstWhatsAppProvider so it can be swapped in
 * via WHATSAPP_PROVIDER=Karix:
 *   - processMessageFromUser(req)          -> inbound webhook -> reformattedMessage | null
 *   - sendMessageToUser(user, messages, extraInfo)
 *   - getTransformMessageForTemplate(reformattedMessages)   (PGR / payment notifications)
 *
 * Outbound payloads follow the Karix RCM "sendMessage" v1 schema
 * (https://rcmapi.instaalerts.zone/services/rcm/sendMessage). Each payload is built in its own
 * small method (buildTextContent / buildTemplateContent / buildAttachmentContent) so that it can
 * be aligned quickly with the API document shared by Karix for your account.
 */
class KarixWhatsAppProvider {

    // ------------------------------------------------------------------ helpers

    withCountryCode(mobileNumber) {
        mobileNumber = (mobileNumber || '').toString().replace(/\D/g, '');
        return mobileNumber.length === 10 ? '91' + mobileNumber : mobileNumber;
    }

    withoutCountryCode(mobileNumber) {
        mobileNumber = (mobileNumber || '').toString().replace(/\D/g, '');
        return mobileNumber.length > 10 ? mobileNumber.slice(-10) : mobileNumber;
    }

    getAuthHeaders() {
        let headers = { 'Content-Type': 'application/json' };
        headers[config.karix.authHeaderName] = 'Bearer ' + config.karix.apiKey;
        return headers;
    }

    /*
     * The state machines and notification services pass ValueFirst template ids.
     * KARIX_TEMPLATE_MAP (JSON: {"<valueFirstId>": "<karixTemplateName>"}) translates them.
     * If no mapping exists the id is sent as-is, so you can also put Karix template names
     * directly in the VALUEFIRST_NOTIFICATION_*_TEMPLATEID env variables.
     */
    resolveTemplateId(templateId) {
        let map = config.karix.templateMap || {};
        return map[templateId] || templateId;
    }

    // ------------------------------------------------------------------ filestore

    async fileStoreAPICall(fileName, fileData, contentType) {
        let url = config.egovServices.egovServicesHost + config.egovServices.egovFilestoreServiceUploadEndpoint;
        url = url + '&tenantId=' + config.rootTenantId;
        let form = new FormData();
        form.append("file", fileData, {
            filename: fileName,
            contentType: contentType || "image/jpg"
        });
        let response = await axios.post(url, form, {
            headers: { ...form.getHeaders() }
        });
        return response.data['files'][0]['fileStoreId'];
    }

    async getFileForFileStoreId(filestoreId) {
        let url = config.egovServices.egovServicesHost + config.egovServices.egovFilestoreServiceDownloadEndpoint;
        url = url + '?tenantId=' + config.rootTenantId + '&fileStoreIds=' + filestoreId;

        let response = await fetch(url, { method: "GET", origin: '*' });
        if (!response.ok)
            throw new Error(`Filestore API error: ${response.status}`);

        response = await response.json();
        if (!response || !response.fileStoreIds || response.fileStoreIds.length === 0 || !response.fileStoreIds[0].url)
            throw new Error('File URL not found in filestore response for ' + filestoreId);

        return response.fileStoreIds[0].url.split(",")[0].toString();
    }

    /*
     * Karix webhooks deliver media either as a direct url or as a mediaId that has to be
     * downloaded from the Karix media API. Download it and push it to eGov filestore.
     */
    async storeIncomingMedia(media) {
        let downloadUrl = media.url || media.mediaUrl || media.link;
        let headers = {};
        if (!downloadUrl && (media.mediaId || media.id)) {
            downloadUrl = config.karix.mediaDownloadUrl.replace('{{mediaId}}', media.mediaId || media.id);
            headers = this.getAuthHeaders();
        }
        if (!downloadUrl) {
            console.error('Karix: no media url / mediaId in incoming message');
            return null;
        }

        try {
            let response = await axios.get(downloadUrl, { headers: headers, responseType: 'arraybuffer' });
            let buffer = Buffer.from(response.data);
            let contentType = media.mimeType || media.mime_type || 'image/jpeg';
            let fileName = 'pgr-whatsapp-' + Date.now() + '.jpg';
            return await this.fileStoreAPICall(fileName, buffer, contentType);
        } catch (error) {
            console.error('Karix: failed to download/store incoming media:', error.message);
            return null;
        }
    }

    // ------------------------------------------------------------------ inbound

    isDeliveryEvent(requestBody) {
        let eventType = requestBody.events && requestBody.events.eventType;
        if (eventType && eventType.toString().toUpperCase().includes('DELIVERY'))
            return true;
        if (requestBody.notificationAttributes || (requestBody.eventContent && !requestBody.eventContent.message))
            return true;
        return false;
    }

    checkForMissedCallNotification(requestBody) {
        return !!(requestBody.Call_id || requestBody.operartor || requestBody.circle);
    }

    getMissedCallValues(requestBody) {
        return {
            message: { input: "mseva", type: "text" },
            user: { mobileNumber: this.withoutCountryCode(requestBody.mobile_number) },
            extraInfo: {
                whatsAppBusinessNumber: this.withoutCountryCode(config.whatsAppBusinessNumber),
                tenantId: config.rootTenantId,
                missedCall: true
            }
        };
    }

    async getUserMessage(message) {
        let contentType = (message.contentType || message.type || 'unknown').toString().toLowerCase();
        let type, input;

        if (contentType === 'text') {
            type = 'text';
            input = message.text && (message.text.body !== undefined ? message.text.body : message.text);
        }
        else if (contentType === 'location') {
            type = 'location';
            let location = message.location || {};
            input = '(' + location.latitude + ',' + location.longitude + ')';
        }
        else if (contentType === 'button' || contentType === 'interactive') {
            type = 'button';
            let button = message.button || {};
            let interactive = message.interactive || {};
            let reply = interactive.button_reply || interactive.list_reply || {};
            input = button.text || button.payload || reply.title || reply.id;
        }
        else if (['media', 'image', 'attachment'].includes(contentType)) {
            let media = message.media || message.attachment || message.image || {};
            let mediaType = (media.type || contentType).toString().toLowerCase();
            if (mediaType === 'image' || (media.mimeType || '').startsWith('image')) {
                type = 'image';
                input = await this.storeIncomingMedia(media);
            } else {
                type = mediaType;
                input = ' ';
            }
        }
        else {
            type = contentType;
            input = ' ';
        }

        return {
            message: { input: input, type: type },
            user: { mobileNumber: this.withoutCountryCode(message.from) },
            extraInfo: {
                whatsAppBusinessNumber: this.withoutCountryCode(message.to || config.whatsAppBusinessNumber),
                tenantId: config.rootTenantId
            }
        };
    }

    async processMessageFromUser(req) {
        let requestBody = req.body;
        if (!requestBody || Object.keys(requestBody).length === 0)
            requestBody = req.query;

        if (this.checkForMissedCallNotification(requestBody))
            return this.getMissedCallValues(requestBody);

        if (this.isDeliveryEvent(requestBody)) {
            let attrs = requestBody.notificationAttributes || {};
            console.log(`Karix delivery event - status: ${attrs.status}, reason: ${attrs.reason}`);
            return null;
        }

        let message = requestBody.eventContent && requestBody.eventContent.message;
        if (!message) {
            console.error('Karix: unrecognised webhook payload', JSON.stringify(requestBody));
            return null;
        }

        return await this.getUserMessage(message);
    }

    // ------------------------------------------------------------------ outbound

    buildTextContent(text) {
        return { preview_url: false, type: "TEXT", text: text };
    }

    buildTemplateContent(templateId, params, bttnUrlComponent) {
        let parameterValues = {};
        (params || []).forEach((param, index) => parameterValues[index.toString()] = param);

        let content = {
            preview_url: false,
            type: "TEMPLATE",
            template: {
                templateId: this.resolveTemplateId(templateId),
                parameterValues: parameterValues
            }
        };
        if (bttnUrlComponent) {
            content.template.buttons = {
                actions: [{ type: "url", index: "0", payload: bttnUrlComponent }]
            };
        }
        return content;
    }

    buildAttachmentContent(type, fileURL, caption) {
        let isPdf = type === 'pdf';
        let attachment = {
            type: isPdf ? "document" : "image",
            url: fileURL,
            mimeType: isPdf ? "application/pdf" : "image/jpeg"
        };
        if (caption) {
            attachment.caption = caption;
            if (isPdf) attachment.fileName = caption;
        }
        return { preview_url: false, type: "ATTACHMENT", attachment: attachment };
    }

    buildRequest(toMobileNumber, content) {
        let request = {
            message: {
                channel: "WABA",
                content: content,
                recipient: {
                    to: this.withCountryCode(toMobileNumber),
                    recipient_type: "individual",
                    reference: { cust_ref: uuid() }
                },
                sender: { from: this.withCountryCode(config.whatsAppBusinessNumber) },
                preferences: {}
            },
            metaData: { version: config.karix.apiVersion }
        };
        if (config.karix.webHookDNId)
            request.message.preferences.webHookDNId = config.karix.webHookDNId;
        return request;
    }

    async getContentForMessage(message, extraInfo) {
        if (typeof message === 'string')
            return this.buildTextContent(message);

        let type = message.type;
        if (type === 'text')
            return this.buildTextContent(message.output);

        if (type === 'template')
            return this.buildTemplateContent(message.output, message.params, message.bttnUrlComponent);

        // image / pdf : output is a filestore id
        try {
            let fileURL = await this.getFileForFileStoreId(message.output);
            let caption = type === 'pdf' && extraInfo && extraInfo.fileName ? extraInfo.fileName + '-' + Date.now() : undefined;
            return this.buildAttachmentContent(type, fileURL, caption);
        } catch (error) {
            console.error('Karix: failed to fetch file from filestore', message.output, error.message);
            return this.buildTextContent('Sorry, unable to load the image/document at this time. Please try again later.');
        }
    }

    async sendMessage(requestBody) {
        try {
            let response = await fetch(config.karix.sendMessageUrl, {
                method: "POST",
                headers: this.getAuthHeaders(),
                body: JSON.stringify(requestBody)
            });
            let responseText = await response.text();
            if (response.status >= 200 && response.status < 300) {
                return responseText ? JSON.parse(responseText) : {};
            }
            console.error('Karix: sendMessage failed with status ' + response.status + ': ' + responseText);
            return undefined;
        } catch (error) {
            console.error('Karix: error in sendMessage:', error.message);
            return undefined;
        }
    }

    async sendMessageToUser(user, messages, extraInfo) {
        try {
            // Karix accepts one message per request; send sequentially to preserve order.
            for (let message of messages) {
                let content = await this.getContentForMessage(message, extraInfo);
                await this.sendMessage(this.buildRequest(user.mobileNumber, content));
            }
        } catch (error) {
            console.error('Karix: error in sendMessageToUser:', error.message);
        }
    }

    async getTransformMessageForTemplate(reformattedMessages) {
        try {
            for (let message of reformattedMessages || []) {
                let content = this.buildTemplateContent(message.extraInfo.templateId, message.extraInfo.params);
                await this.sendMessage(this.buildRequest(message.user.mobileNumber, content));
            }
        } catch (error) {
            console.error('Karix: error in getTransformMessageForTemplate:', error.message);
        }
    }
}

module.exports = new KarixWhatsAppProvider();
