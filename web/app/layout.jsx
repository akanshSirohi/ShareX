import "./globals.css";
import "./zen.css";
import "./themes.css";
import en from "../locales/en.json" with { type: "json" };

export const metadata = {
  title: en.page_title,
  description: en.page_description,
};

const initializeAppearance = `try {
  var mode = localStorage.getItem('sharex-mode');
  document.documentElement.classList.toggle('dark', mode ? mode === 'dark' : matchMedia('(prefers-color-scheme: dark)').matches);
} catch (_) {}`;

export default function RootLayout({ children }) {
  return <html lang="en" suppressHydrationWarning><head><script dangerouslySetInnerHTML={{ __html: initializeAppearance }} /></head><body>{children}</body></html>;
}
