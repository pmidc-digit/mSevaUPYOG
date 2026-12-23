import i18next from "i18next";
// Local language files. Bundled with the app: no API call, nothing stored in localStorage.
// Each file is a flat JSON object: { "CODE": "Message", ... }
import en_IN from "./en_IN.json";
import hi_IN from "./hi_IN.json";

const NAMESPACE = "translations";

// Register a new language by adding its JSON file above and an entry here.
const localResources = {
  en_IN,
  hi_IN,
};

export const normaliseLocale = (locale = "en_IN") => (locale.indexOf("_IN") === -1 ? `${locale}_IN` : locale);

// Accepts either a flat object { CODE: "msg" } or the API array format [{ code, message }].
const toKeyValue = (messages) =>
  Array.isArray(messages)
    ? messages.reduce((obj, item) => {
        if (item && item.code) obj[item.code] = item.message;
        return obj;
      }, {})
    : { ...(messages || {}) };

export const getSupportedLocales = () => Object.keys(localResources);

export const getLocalMessages = (locale) => toKeyValue(localResources[normaliseLocale(locale)]);

// Shape expected by i18next's `resources` init option.
export const getLocalResources = () =>
  getSupportedLocales().reduce((acc, locale) => {
    acc[locale] = { [NAMESPACE]: getLocalMessages(locale) };
    return acc;
  }, {});

// Push the local messages for a locale (or all locales) into i18next.
export const applyLocalTranslations = (locale) => {
  const locales = locale ? [normaliseLocale(locale)] : getSupportedLocales();
  locales.forEach((lng) => {
    i18next.addResourceBundle(lng, NAMESPACE, getLocalMessages(lng), true, true);
  });
};

// Add or override translations at runtime (in memory only).
export const addLocalTranslations = (locale, messages = {}) => {
  const lng = normaliseLocale(locale);
  localResources[lng] = { ...getLocalMessages(lng), ...toKeyValue(messages) };
  if (i18next.isInitialized) applyLocalTranslations(lng);
};
