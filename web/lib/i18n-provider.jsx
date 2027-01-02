"use client";

import { createContext, useContext, useEffect, useMemo, useState } from "react";
import { createTranslator, defaultLocale, locales, resolveLocale } from "./i18n";
import { formatSize } from "./api";

const I18nContext = createContext(null);

export function I18nProvider({ children }) {
  const [locale, setLocale] = useState(null);
  const t = useMemo(() => createTranslator(locale), [locale]);

  useEffect(() => {
    const controller = new AbortController();
    const timeout = setTimeout(() => controller.abort(), 2000);
    let active = true;
    async function loadLanguage() {
      let deviceLanguage;
      try {
        const response = await fetch("/portal-language", { cache: "no-store", signal: controller.signal });
        if (response.ok) deviceLanguage = (await response.json())?.language;
      } catch {
        // The standalone export can still follow the browser language.
      } finally {
        clearTimeout(timeout);
      }
      if (active) setLocale(resolveLocale(deviceLanguage, navigator.languages?.length ? navigator.languages : [navigator.language]));
    }
    loadLanguage();
    return () => {
      active = false;
      clearTimeout(timeout);
      controller.abort();
    };
  }, []);

  useEffect(() => {
    if (!locale) return;
    document.documentElement.lang = locale;
    document.documentElement.dir = locales[locale].direction;
    document.title = t("page_title");
    document.querySelector('meta[name="description"]')?.setAttribute("content", t("page_description"));
  }, [locale, t]);

  if (!locale) return null;
  return <I18nContext.Provider value={{ locale, t, formatSize: (bytes) => formatSize(bytes, locale) }}>{children}</I18nContext.Provider>;
}

const fallback = { locale: defaultLocale, t: createTranslator(defaultLocale), formatSize };

export function useI18n() {
  return useContext(I18nContext) ?? fallback;
}
