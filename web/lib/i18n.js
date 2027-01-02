import en from "../locales/en.json" with { type: "json" };
import es from "../locales/es.json" with { type: "json" };
import fi from "../locales/fi.json" with { type: "json" };
import ru from "../locales/ru.json" with { type: "json" };
import pt from "../locales/pt.json" with { type: "json" };
import hi from "../locales/hi.json" with { type: "json" };

export const defaultLocale = "en";
export const locales = {
  en: { direction: "ltr", messages: en },
  es: { direction: "ltr", messages: es },
  fi: { direction: "ltr", messages: fi },
  ru: { direction: "ltr", messages: ru },
  pt: { direction: "ltr", messages: pt },
  hi: { direction: "ltr", messages: hi },
};

function languageTag(value) {
  if (typeof value !== "string" || !value) return null;
  try {
    return new Intl.Locale(value).baseName;
  } catch {
    return null;
  }
}

export function resolveLocale(deviceLanguage, browserLanguages = []) {
  const deviceTag = languageTag(deviceLanguage);
  const tags = deviceTag ? [deviceTag] : browserLanguages.map(languageTag).filter(Boolean);
  for (const tag of tags) {
    const parts = tag.split("-");
    while (parts.length) {
      const candidate = parts.join("-");
      if (Object.hasOwn(locales, candidate)) return candidate;
      parts.pop();
    }
  }
  return defaultLocale;
}

export function createTranslator(locale) {
  locale = resolveLocale(locale);
  const selected = locales[locale].messages;
  const numbers = new Intl.NumberFormat(locale);
  const plurals = new Intl.PluralRules(locale);
  return (key, values = {}) => {
    const message = Object.hasOwn(selected, key) ? selected[key] : Object.hasOwn(en, key) ? en[key] : undefined;
    const template = typeof message === "string" ? message
      : message?.[plurals.select(values.count ?? 0)] ?? message?.other;
    return (template ?? key).replace(/\{(\w+)\}/g, (placeholder, name) => {
      if (!Object.hasOwn(values, name)) return placeholder;
      const value = values[name];
      return typeof value === "number" ? numbers.format(value) : String(value);
    });
  };
}
