import i18next from "i18next";
import {
  applyLocalTranslations,
  addLocalTranslations,
  getLocalMessages,
  normaliseLocale,
} from "../../../translations/languages";

// Localization is served entirely from local JSON files (see src/translations/languages).
// No call is made to the localization API and no translations are cached in localStorage.

// Remove translation caches written to localStorage by the previous API-based implementation.
const clearLegacyLocaleCache = () => {
  try {
    Object.keys(window.localStorage)
      .filter((key) => key.startsWith("Digit.Locale."))
      .forEach((key) => window.localStorage.removeItem(key));
  } catch (e) {
    // storage not available; nothing to clean
  }
};
clearLegacyLocaleCache();

const toMessageList = (locale) =>
  Object.entries(getLocalMessages(locale)).map(([code, message]) => ({ code, message, locale }));

export const LocalizationService = {
  // Kept for backward compatibility with existing callers: `modules` and `tenantId` are ignored,
  // all keys for the locale come from its local JSON file.
  getLocale: async ({ locale = "en_IN" } = {}) => {
    const lng = normaliseLocale(locale);
    applyLocalTranslations(lng);
    return toMessageList(lng);
  },
  changeLanguage: (locale, tenantId) => {
    const lng = normaliseLocale(locale);
    applyLocalTranslations(lng);
    // Only the selected language is remembered, not translation data.
    localStorage.setItem("Employee.locale", locale);
    localStorage.setItem("Citizen.locale", locale);
    Digit.SessionStorage.set("locale", locale);
    i18next.changeLanguage(locale);
  },
  // Add translations at runtime (in memory only).
  addLocalTranslations: (locale = "en_IN", messages = {}) => addLocalTranslations(locale, messages),
  updateResources: (locale = "en_IN", messages = []) => addLocalTranslations(locale, messages),
};
