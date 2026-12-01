const config = require('../env-variables');
const fetch = require('node-fetch');
const axios = require('axios');
const FormData = require('form-data');

/**
 * Karix RCM API for WhatsApp channel provider.
 * Handles incoming user webhooks (text, location, image) and outgoing
 * conversational messages via https://rcmapi.instaalerts.zone/services/rcm/sendMessage.
 */
class KarixWhatsAppProvider {

    /**
     * Normalizes a phone number to 10 digits (strips leading '91' country code if present).
     */
    normalizeMobileNumber(phone) {
        if (!phone) return '';
        const str = String(phone).trim();
        return str.startsWith('91') && str.length === 12 ? str.slice(2) : str;
    }

    /**
     * Ensures a phone number has the '91' country code prefix for Karix API calls.
     */
    withCountryCode(phone) {
        if (!phone) return '';
        const str = String(phone).trim();
        return str.startsWith('91') && str.length === 12 ? str : '91' + str;
    }

    /**
     * Uploads a binary buffer to eGov Filestore and returns its fileStoreId.
     */
    async fileStoreAPICall(fileName, fileData, contentType = 'image/jpeg') {
        let url = config.egovServices.egovServicesHost + config.egovServices.egovFilestoreServiceUploadEndpoint;
        url = url + '&tenantId=' + config.rootTenantId;

        const form = new FormData();
        form.append('file', fileData, {
            filename: fileName,
            contentType
        });

        const response = await axios.post(url, form, {
            headers: {
                ...form.getHeaders()
            }
        });

        const filestore = response.data;
        return filestore['files'][0]['fileStoreId'];
    }

    /**
     * Downloads an incoming media attachment from Karix's fileLink and stores it in eGov Filestore.
     */
    async downloadMediaAndStore(fileLink, mimeType = 'image/jpeg') {
        if (!fileLink) {
            console.error('Karix media download error: fileLink is missing');
            return null;
        }

        try {
            const response = await axios.get(fileLink, {
                responseType: 'arraybuffer',
                headers: {
                    'Authentication': `Bearer ${config.karixWhatsAppProvider.authToken}`,
                    'Content-Type': 'application/json'
                }
            });

            const ext = mimeType.includes('png') ? 'png' : 'jpg';
            const fileName = `pgr-whatsapp-${Date.now()}.${ext}`;
            const buffer = Buffer.from(response.data);

            return await this.fileStoreAPICall(fileName, buffer, mimeType);
        } catch (error) {
            console.error('Error downloading Karix media or uploading to filestore:', error.message);
            return null;
        }
    }

    /**
     * Resolves a fileStoreId to its public/download URL from eGov Filestore.
     */
    async getFileForFileStoreId(filestoreId) {
        try {
            let url = config.egovServices.egovServicesHost + config.egovServices.egovFilestoreServiceDownloadEndpoint;
            url = `${url}?tenantId=${config.rootTenantId}&fileStoreIds=${filestoreId}`;

            let response = await fetch(url, { method: 'GET', origin: '*' });
            if (!response.ok) {
                throw new Error(`Filestore API error: ${response.status}`);
            }

            response = await response.json();
            if (!response || !response.fileStoreIds || response.fileStoreIds.length === 0 || !response.fileStoreIds[0].url) {
                throw new Error('File URL not found in filestore response');
            }

            const fileURL = response['fileStoreIds'][0]['url'].split(',');
            return fileURL[0].toString();
        } catch (error) {
            console.error('Error retrieving file from filestore:', error.message);
            throw error;
        }
    }

    /**
     * Downloads a file from a URL and returns its base64-encoded string.
     */
    async fetchUrlAsBase64(fileURL) {
        const response = await axios.get(fileURL, { responseType: 'arraybuffer' });
        return Buffer.from(response.data).toString('base64');
    }

    /**
     * Parses an incoming Karix webhook request into the internal chatbot message format.
     * Returns null for non-user-initiated events (e.g. delivery notifications).
     */
    async processMessageFromUser(req) {
        try {
            const requestBody = (req.body && Object.keys(req.body).length > 0) ? req.body : req.query;
            if (!requestBody || !requestBody.eventContent || !requestBody.eventContent.message) {
                return null;
            }

            if (requestBody.events && requestBody.events.eventType && requestBody.events.eventType !== 'User initiated') {
                return null;
            }

            const msg = requestBody.eventContent.message;
            const contentType = msg.contentType || msg.type;

            let type = 'unknown';
            let input = ' ';

            if (contentType === 'text' && msg.text && typeof msg.text.body === 'string') {
                type = 'text';
                input = msg.text.body;
            } else if (contentType === 'location' && msg.location) {
                type = 'location';
                input = `(${msg.location.latitude},${msg.location.longitude})`;
            } else if (contentType === 'ATTACHMENT' && msg.attachmentType === 'image' && msg.image) {
                type = 'image';
                input = await this.downloadMediaAndStore(
                    msg.image.fileLink,
                    msg.image.mime_type || 'image/jpeg'
                );
            } else if (contentType === 'button' && msg.button && msg.button.text) {
                type = 'button';
                input = msg.button.text;
            } else if (contentType === 'interactive' && msg.interactive) {
                type = 'text';
                input = (msg.interactive.button_reply && msg.interactive.button_reply.title) ||
                        (msg.interactive.list_reply && msg.interactive.list_reply.title) || ' ';
            }

            const businessNumber = msg.to || config.whatsAppBusinessNumber;

            return {
                message: {
                    input,
                    type
                },
                user: {
                    mobileNumber: this.normalizeMobileNumber(msg.from)
                },
                extraInfo: {
                    whatsAppBusinessNumber: this.normalizeMobileNumber(businessNumber),
                    tenantId: config.rootTenantId
                }
            };
        } catch (error) {
            console.error('Error processing Karix incoming message:', error.message);
            return null;
        }
    }

    /**
     * Builds a single Karix RCM sendMessage payload for an outgoing message item.
     */
    async buildKarixPayload(user, msgItem, extraInfo) {
        const fromNumber = this.withCountryCode(
            (extraInfo && extraInfo.whatsAppBusinessNumber) || config.whatsAppBusinessNumber
        );
        const toNumber = this.withCountryCode(user.mobileNumber);

        let type = 'text';
        let messageContent = msgItem;

        if (typeof msgItem === 'object' && msgItem !== null) {
            type = msgItem.type || 'text';
            messageContent = msgItem.output;
        }

        let content;

        if (type === 'text') {
            content = {
                preview_url: false,
                text: String(messageContent || ''),
                type: 'TEXT'
            };
        } else if (type === 'location') {
            const loc = (typeof msgItem === 'object' && msgItem.location) ? msgItem.location : messageContent;
            content = {
                preview_url: false,
                type: 'LOCATION',
                location: {
                    longitude: loc.longitude,
                    latitude: loc.latitude,
                    ...(loc.name ? { name: loc.name } : {}),
                    ...(loc.address ? { address: loc.address } : {})
                }
            };
        } else if (type === 'template') {
            const parameterValues = {};
            if (typeof msgItem === 'object' && Array.isArray(msgItem.params)) {
                msgItem.params.forEach((param, idx) => {
                    parameterValues[String(idx)] = String(param);
                });
            }
            content = {
                type: 'TEMPLATE',
                template: {
                    templateId: String(messageContent || ''),
                    parameterValues
                }
            };
        } else if (type === 'image') {
            try {
                const fileURL = await this.getFileForFileStoreId(messageContent);
                const base64Data = await this.fetchUrlAsBase64(fileURL);
                content = {
                    type: 'ATTACHMENT',
                    attachment: {
                        type: 'image',
                        caption: (typeof msgItem === 'object' && msgItem.caption) ? msgItem.caption : '',
                        mimeType: 'image/jpeg',
                        attachmentData: base64Data
                    }
                };
            } catch (error) {
                console.error('Error preparing Karix image attachment:', error.message);
                content = {
                    preview_url: false,
                    text: 'Sorry, unable to load the image/document at this time. Please try again later.',
                    type: 'TEXT'
                };
            }
        } else if (type === 'pdf' || type === 'document') {
            try {
                const fileURL = await this.getFileForFileStoreId(messageContent);
                const baseName = (extraInfo && extraInfo.fileName) ? extraInfo.fileName : 'document';
                content = {
                    type: 'ATTACHMENT',
                    attachment: {
                        type: 'document',
                        url: fileURL,
                        fileName: `${baseName}-${Date.now()}.pdf`
                    }
                };
            } catch (error) {
                console.error('Error preparing Karix document attachment:', error.message);
                content = {
                    preview_url: false,
                    text: 'Sorry, unable to load the image/document at this time. Please try again later.',
                    type: 'TEXT'
                };
            }
        } else {
            content = {
                preview_url: false,
                text: String(messageContent || ''),
                type: 'TEXT'
            };
        }

        return {
            message: {
                channel: 'WABA',
                content,
                recipient: {
                    to: toNumber,
                    recipient_type: 'individual'
                },
                sender: {
                    from: fromNumber
                },
                preferences: {
                    webHookDNId: config.karixWhatsAppProvider.webHookDNId
                }
            },
            metaData: {
                version: config.karixWhatsAppProvider.metaDataVersion
            }
        };
    }

    /**
     * Sends a single payload to the Karix RCM sendMessage endpoint.
     */
    async sendMessage(requestBody) {
        try {
            const url = config.karixWhatsAppProvider.sendMessageUrl;
            const response = await fetch(url, {
                method: 'POST',
                headers: {
                    'Content-Type': 'application/json',
                    'Authentication': `Bearer ${config.karixWhatsAppProvider.authToken}`
                },
                body: JSON.stringify(requestBody)
            });

            if (response.status === 200) {
                const result = await response.json();
                if (result.statusCode && result.statusCode !== '200') {
                    console.error('Karix API error:', result.statusDesc || JSON.stringify(result));
                }
                return result;
            }

            console.error('Karix sendMessage failed with HTTP status:', response.status);
            return undefined;
        } catch (error) {
            console.error('Error in Karix sendMessage:', error.message);
            return undefined;
        }
    }

    /**
     * Sends one or more outgoing messages to the user via Karix.
     */
    async sendMessageToUser(user, messages, extraInfo) {
        try {
            for (const msgItem of messages) {
                const payload = await this.buildKarixPayload(user, msgItem, extraInfo);
                await this.sendMessage(payload);
            }
        } catch (error) {
            console.error('Error in Karix sendMessageToUser:', error.message);
        }
    }
}

module.exports = new KarixWhatsAppProvider();
