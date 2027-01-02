"use client";

import { useI18n } from "@/lib/i18n-provider";
import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { documentType } from "@/lib/preview";

const pdf = { workerSrc: "/players/pdf/build/pdf.worker.min.mjs", assetsUrl: "/players/pdf/", workerFallbackCdn: false };
const toolbarItems = { download: false };

export function DocumentViewer({ item, source, onReady, onError }) {
  const { t } = useI18n();
  const type = documentType(item);
  const [Viewer, setViewer] = useState(null);
  const [theme, setTheme] = useState("light");
  const [narrow, setNarrow] = useState(false);
  const viewer = useRef(null);
  const thumbnails = useMemo(() => ({ width: narrow ? 64 : 120 }), [narrow]);
  const labels = useMemo(() => ({
    toolbar: t("document_toolbar"),
    previousPage: t("previous_page"),
    nextPage: t("next_page"),
    pageNumber: t("document_page_number"),
    zoomIn: t("zoom_in"),
    zoomOut: t("zoom_out"),
    resetZoom: t("document_reset_zoom"),
    fitWidth: t("document_fit_width"),
    rotate: t("document_rotate"),
    thumbnails: t("document_thumbnails"),
    pageLabel: (page) => t("document_page", { page }),
    search: t("document_search"),
    download: t("download"),
    print: t("document_print"),
    singlePage: t("document_single_page"),
    continuous: t("document_continuous"),
    switchToContinuous: t("document_switch_to_continuous"),
    switchToSinglePage: t("document_switch_to_single_page"),
    loading: t("loading_preview_2"),
    loadingProgress: (percent) => t("document_loading_progress", { percent }),
    error: () => t("can_t_preview_this_file"),
    searchPlaceholder: t("document_search_placeholder"),
    nextMatch: t("document_next_match"),
    previousMatch: t("document_previous_match"),
    closeSearch: t("document_close_search"),
    noMatches: t("document_no_matches"),
    matches: (current, total) => t("document_matches", { current, total }),
    passwordTitle: t("document_password_title"),
    passwordIncorrect: t("incorrect_password"),
    passwordPlaceholder: t("password"),
    passwordSubmit: t("unlock"),
    passwordCancel: t("cancel"),
  }), [t]);
  const callbacks = useRef({ onReady, onError });
  callbacks.current = { onReady, onError };
  useEffect(() => {
    let active = true;
    import("omni-doc-viewer/react").then((module) => { if (active) setViewer(() => module.DocViewer); })
      .catch(() => { if (active) callbacks.current.onError(); });
    const readTheme = () => setTheme(document.documentElement.classList.contains("dark") ? "dark" : "light");
    readTheme();
    const observer = new MutationObserver(readTheme);
    observer.observe(document.documentElement, { attributes: true, attributeFilter: ["class"] });
    const screen = window.matchMedia("(max-width: 639px)");
    const readScreen = () => setNarrow(screen.matches);
    readScreen();
    screen.addEventListener("change", readScreen);
    return () => { active = false; observer.disconnect(); screen.removeEventListener("change", readScreen); };
  }, []);
  useEffect(() => {
    const frame = requestAnimationFrame(() => viewer.current?.fitWidth());
    return () => cancelAnimationFrame(frame);
  }, [narrow]);
  const loaded = useCallback(() => callbacks.current.onReady(), []);
  const failed = useCallback(() => callbacks.current.onError(), []);
  return <div className="document-preview h-full min-h-0 w-full min-w-0" aria-label={t("document_viewer")} onClick={(event) => {
    if (event.target.closest("button")?.getAttribute("aria-label") === labels.thumbnails) {
      requestAnimationFrame(() => viewer.current?.fitWidth());
    }
  }}>
    {Viewer && <Viewer ref={viewer} source={source} type={type} toolbar={type !== "html"} pagination thumbnails={thumbnails} height="100%" style={{ height: "100%" }} initialZoom="fit-width" theme={theme}
      pdf={pdf} labels={labels} toolbarItems={toolbarItems} loading={null} errorFallback={() => null} onLoad={loaded} onError={failed} />}
  </div>;
}
