import i18next from "i18next";
import { addLocalTranslations, normaliseLocale } from "../../../translations/languages";
import { loadModules, getLoadedModules } from "../../../translations/remote";

// Translations come from static per-module JSON files (see src/translations/remote.js),
// fetched only when a module is first needed and cached by the browser over HTTP.
// Small bundled overrides live in src/translations/languages. Nothing is stored in localStorage.

// Remove translation caches written to localStorage by the old API-based implementation.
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

export const LocalizationService = {
  // Loads the given modules (e.g. ["rainmaker-common", "rainmaker-pt"]) for the locale.
  // tenantId is only used if the request has to fall back to the localization API.
  getLocale: async ({ modules = [], locale = "en_IN", tenantId } = {}) => loadModules({ modules, locale, tenantId }),

  changeLanguage: (locale, tenantId) => {
    const lng = normaliseLocale(locale);
    localStorage.setItem("Employee.locale", locale);
    localStorage.setItem("Citizen.locale", locale);
    Digit.SessionStorage.set("locale", locale);
    // Load the modules already in use for the new language, then switch.
    loadModules({ modules: getLoadedModules(), locale: lng, tenantId }).finally(() => i18next.changeLanguage(locale));
  },

  // Add translations at runtime (in memory only).
  addLocalTranslations: (locale = "en_IN", messages = {}) => addLocalTranslations(locale, messages),
  updateResources: (locale = "en_IN", messages = []) => addLocalTranslations(locale, messages),
};
