import assert from "node:assert/strict";
import test from "node:test";
import { createTranslator, defaultLocale, locales, resolveLocale } from "../lib/i18n.js";
import { portalMessage } from "../lib/portal-messages.js";

const placeholders = (text) => [...text.matchAll(/\{(\w+)\}/g)].map((match) => match[1]).sort();
const english = locales[defaultLocale].messages;

for (const [locale, { messages }] of Object.entries(locales)) {
  test(`${locale} catalog preserves message keys, placeholders, and plural forms`, () => {
    const pluralCategories = new Intl.PluralRules(locale).resolvedOptions().pluralCategories;
    for (const [key, value] of Object.entries(messages)) {
      assert.ok(Object.hasOwn(english, key), `Unknown key: ${key}`);
      if (typeof english[key] === "string") {
        assert.equal(typeof value, "string", key);
        assert.ok(value.trim(), key);
        assert.deepEqual(placeholders(value), placeholders(english[key]), key);
      } else {
        assert.ok(value && typeof value === "object" && Object.hasOwn(value, "other"), key);
        for (const [category, message] of Object.entries(value)) {
          assert.ok(pluralCategories.includes(category), `${key}.${category}`);
          assert.equal(typeof message, "string", `${key}.${category}`);
          assert.ok(message.trim(), `${key}.${category}`);
          assert.deepEqual(placeholders(message), placeholders(english[key][category] ?? english[key].other), `${key}.${category}`);
        }
      }
    }
  });
}

test("the Android locale takes precedence over the browser locale", () => {
  assert.equal(resolveLocale("en-US", ["es-MX"]), "en");
  assert.equal(resolveLocale("es-MX", ["en-US"]), "es");
  assert.equal(resolveLocale("fr-CA", ["es-MX"]), "en");
  assert.equal(resolveLocale("fi-FI", ["en-US"]), "fi");
  assert.equal(resolveLocale("ru-RU", ["en-US"]), "ru");
  assert.equal(resolveLocale("pt-BR", ["en-US"]), "pt");
  assert.equal(resolveLocale("pt-PT", ["en-US"]), "pt");
  assert.equal(resolveLocale("hi-IN", ["en-US"]), "hi");
});

test("Finnish, Russian, Portuguese, and Hindi use their own plural forms", () => {
  const fi = createTranslator("fi");
  const ru = createTranslator("ru");
  const pt = createTranslator("pt");
  const hi = createTranslator("hi");
  assert.equal(fi("apps_count", { count: 2 }), "2 sovellusta");
  assert.equal(ru("apps_count", { count: 21 }), "21 приложение");
  assert.equal(ru("apps_count", { count: 22 }), "22 приложения");
  assert.equal(ru("apps_count", { count: 25 }), "25 приложений");
  assert.equal(pt("apps_count", { count: 2 }), "2 aplicativos");
  assert.equal(hi("upload_success", { count: 1 }), "1 फ़ाइल अपलोड हुई।");
  assert.equal(hi("upload_success", { count: 2 }), "2 फ़ाइलें अपलोड हुईं।");
});

test("the browser locale is used when no Android locale is available", () => {
  assert.equal(resolveLocale("", ["fr-CA", "es-MX", "en-US"]), "es");
  assert.equal(resolveLocale(undefined, ["invalid_tag"]), "en");
});

test("translations format plurals and preserve literal interpolation values", () => {
  const t = createTranslator("es");
  assert.equal(t("apps_count", { count: 1 }), "1 aplicación");
  assert.equal(t("apps_count", { count: 2 }), "2 aplicaciones");
  assert.equal(t("select_item", { name: "{count}.txt" }), "Seleccionar {count}.txt");
  assert.equal(createTranslator("invalid_tag")("files"), "Files");
  assert.equal(portalMessage(t, "Incorrect password"), "Contraseña incorrecta");
  assert.equal(
    portalMessage(t, "report: final.pdf: An item with this name already exists at the destination"),
    "report: final.pdf: Ya existe un elemento con ese nombre en el destino.",
  );
  assert.equal(portalMessage(t, "Unrecognized device diagnostic"), "Unrecognized device diagnostic");
});
