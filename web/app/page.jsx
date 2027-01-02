import { Portal } from "@/components/portal";
import { I18nProvider } from "@/lib/i18n-provider";

export default function Page() {
  return <I18nProvider><Portal /></I18nProvider>;
}
