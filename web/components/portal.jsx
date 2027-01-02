"use client";

import { useI18n } from "@/lib/i18n-provider";
import { portalMessage } from "@/lib/portal-messages";
import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { LayoutGrid, List, FileVideo, FileAudio, FileArchive, FileSpreadsheet, FileCode, Presentation, ArrowDown, Copy, FolderInput, ArrowUpLeft, Check, ChevronLeft, ChevronRight, Download, ExternalLink, File, FileImage, FileText, Folder, FolderOpen, FolderPlus, HardDrive, Info, LoaderCircle, Lock, MoreHorizontal, Package, Plug, RefreshCw, Search, ShieldCheck, Smartphone, Trash2, Upload, Wifi, X } from "lucide-react";
import { Toaster, toast } from "sonner";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Sidebar, SidebarContent, SidebarFooter, SidebarGroup, SidebarGroupContent, SidebarGroupLabel, SidebarHeader, SidebarInset, SidebarMenu, SidebarMenuButton, SidebarMenuItem, SidebarProvider, SidebarRail, SidebarSeparator, SidebarTrigger, useSidebar } from "@/components/ui/sidebar";
import { Breadcrumb, BreadcrumbItem, BreadcrumbLink, BreadcrumbList, BreadcrumbPage, BreadcrumbSeparator } from "@/components/ui/breadcrumb";
import { Avatar, AvatarFallback } from "@/components/ui/avatar";
import { TransferDialog } from "@/components/transfer-dialog";
import { DeviceDialog } from "@/components/device-dialog";
import { webVersion, fileCategory, compareFiles } from "@/lib/display";
import { FilePreview } from "@/components/file-preview";
import { FileMenuActions } from "@/components/file-menu-actions";
import { ContextMenu, ContextMenuContent, ContextMenuTrigger } from "@/components/ui/context-menu";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { Checkbox } from "@/components/ui/checkbox";
import { InputGroup, InputGroupAddon, InputGroupInput } from "@/components/ui/input-group";
import { DropdownMenu, DropdownMenuContent, DropdownMenuTrigger, DropdownMenuGroup, DropdownMenuRadioGroup, DropdownMenuRadioItem } from "@/components/ui/dropdown-menu";
import { Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { AlertDialog, AlertDialogContent, AlertDialogDescription, AlertDialogFooter, AlertDialogHeader, AlertDialogTitle, AlertDialogCancel, AlertDialogAction } from "@/components/ui/alert-dialog";
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Empty, EmptyHeader, EmptyTitle, EmptyDescription, EmptyMedia, EmptyContent } from "@/components/ui/empty";
import { Separator } from "@/components/ui/separator";
import { Skeleton } from "@/components/ui/skeleton";
import { AppearanceControls } from "@/components/appearance-controls";
import { UploadDialog } from "@/components/upload-dialog";
import { NameDialog } from "@/components/name-dialog";
import { PasswordGate } from "@/components/password-gate";
import { actionUrl, parentLocation, request } from "@/lib/api";
import { cn } from "@/lib/utils";

const sections = [
  { id: "files", title: "files", icon: FolderOpen, description: "browse_and_manage_files_on_your" },
  { id: "apps", title: "apps", icon: Package, description: "download_installed_apps_from_your_device" },
  { id: "plugins", title: "plugins", icon: Plug, description: "open_the_tools_installed_on_your" },
];
const PAGE_SIZE = 50;
const sortFields = ["name", "type", "size", "modified"];
const fileTypeKeys = {
  folder: "folder",
  file: "file_type_other",
  image: "file_type_image",
  video: "file_type_video",
  audio: "file_type_audio",
  pdf: "file_type_pdf",
  archive: "file_type_archive",
  spreadsheet: "file_type_spreadsheet",
  presentation: "file_type_presentation",
  code: "file_type_code",
  document: "file_type_document",
  app: "app",
};

function SortButton({ field, sort, onSort, children }) {
  const { t } = useI18n();
  const active = sort.field === field;
  return <Button variant="ghost" size="sm" aria-label={active ? (sort.descending ? t("sort_by_field_descending", { field: children }) : t("sort_by_field_ascending", { field: children })) : t("sort_by_field", { field: children })} onClick={() => onSort(field)}>{children}<ArrowDown data-icon="inline-end" className={cn(!active && "opacity-40", active && !sort.descending && "rotate-180")} /></Button>;
}

function FileSort({ sort, onSort }) {
  const { t } = useI18n();
  const label = t(sort.field);
  return <div className="flex items-center gap-1">
    <DropdownMenu><DropdownMenuTrigger asChild><Button variant="outline" size="sm" aria-label={t("choose_sort_field")}>{t("sort_by", { field: label })}</Button></DropdownMenuTrigger>
      <DropdownMenuContent align="end"><DropdownMenuGroup><DropdownMenuRadioGroup value={sort.field} onValueChange={(field) => { if (field !== sort.field) onSort(field); }}>
        {sortFields.map((field) => <DropdownMenuRadioItem key={field} value={field}>{t(field)}</DropdownMenuRadioItem>)}
      </DropdownMenuRadioGroup></DropdownMenuGroup></DropdownMenuContent>
    </DropdownMenu>
    <Button variant="outline" size="icon-sm" aria-label={sort.descending ? t("sort_ascending") : t("sort_descending")} title={sort.descending ? t("descending_switch_to_ascending") : t("ascending_switch_to_descending")} onClick={() => onSort(sort.field)}><ArrowDown className={cn(!sort.descending && "rotate-180")} /></Button>
  </div>;
}

function NavigationButton({ onClick, ...props }) {
  const { setOpenMobile } = useSidebar();
  return <SidebarMenuButton {...props} onClick={(event) => { onClick?.(event); setOpenMobile(false); }} />;
}

function ItemIcon({ item, large = false }) {
  const [thumbnailFailed, setThumbnailFailed] = useState(false);
  const category = fileCategory(item);
  const iconClass = cn("shrink-0 text-muted-foreground", large ? "size-12" : "size-5");
  if (item.directory) return <Folder className={iconClass} />;
  if (item.mime?.startsWith("image/")) return thumbnailFailed ? <FileImage className={iconClass} /> : <img src={actionUrl("thumbImage", { location: item.location })} alt="" loading="lazy" className={cn("shrink-0 rounded object-cover", large ? "size-24" : "size-9")} onError={() => setThumbnailFailed(true)} />;
  const Icon = { video: FileVideo, audio: FileAudio, pdf: FileText, archive: FileArchive, spreadsheet: FileSpreadsheet, presentation: Presentation, code: FileCode, document: FileText, image: FileImage, app: Package }[category] || File;
  return <Icon data-file-type={category} className={iconClass} />;
}

function NothingHere({ title, description, icon: Icon = FolderOpen, children }) {
  return <Empty className="min-h-72"><EmptyHeader><EmptyMedia variant="icon"><Icon /></EmptyMedia><EmptyTitle>{title}</EmptyTitle><EmptyDescription>{description}</EmptyDescription></EmptyHeader>{children && <EmptyContent>{children}</EmptyContent>}</Empty>;
}

export function Portal() {
  const { t, locale, formatSize } = useI18n();
  const [authorization, setAuthorization] = useState("waiting");
  const [authError, setAuthError] = useState("");
  const [authAttempt, setAuthAttempt] = useState(0);
  const [tab, setTab] = useState("files");
  const [location, setLocation] = useState("");
  const [state, setState] = useState(null);
  const [items, setItems] = useState([]);
  const [rootFolders, setRootFolders] = useState([]);
  const [transferTarget, setTransferTarget] = useState(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");
  const [query, setQuery] = useState("");
  const [selected, setSelected] = useState(new Set());
  const [sort, setSort] = useState({ field: "name", descending: false });
  const [page, setPage] = useState(0);
  const [uploadOpen, setUploadOpen] = useState(false);
  const [droppedFiles, setDroppedFiles] = useState(null);
  const [nameTarget, setNameTarget] = useState(null);
  const [deleteTarget, setDeleteTarget] = useState(null);
  const [deleting, setDeleting] = useState(false);
  const [preview, setPreview] = useState(null);
  const [aboutOpen, setAboutOpen] = useState(false);
  const [deviceOpen, setDeviceOpen] = useState(false);
  const [connected, setConnected] = useState(false);
  const [viewMode, setViewMode] = useState("list");
  useEffect(() => { try { if (localStorage.getItem("sharex-view") === "grid") setViewMode("grid"); } catch (_) {} }, []);
  function changeView(mode) { setViewMode(mode); try { localStorage.setItem("sharex-view", mode); } catch (_) {} }

  const [dragging, setDragging] = useState(false);
  const listingRequest = useRef(null);
  const section = sections.find((entry) => entry.id === tab);
  const sectionTitle = t(section.title);

  const canModify = state && !state.privateMode && !state.restrictModify;
  const canUpload = state && !state.downloadOnly;

  useEffect(() => {
    let timer;
    const controller = new AbortController();
    setAuthorization("waiting");
    setAuthError("");
    async function authorize() {
      try {
        const result = await request("auth", {}, { signal: controller.signal, json: false });
        if (controller.signal.aborted) return;
        if (result === "true") setAuthorization("approved");
        else if (result === "password") setAuthorization("password");
        else if (result === "denied") setAuthorization("denied");
        else timer = setTimeout(authorize, 1500);
      } catch (failure) {
        if (!controller.signal.aborted) setAuthError("cannot_connect_to_your_device_check");
      }
    }
    authorize();
    return () => { controller.abort(); clearTimeout(timer); };
  }, [authAttempt]);

  useEffect(() => {
    function expired() {
      listingRequest.current?.abort();
      setPreview(null); setTransferTarget(null); setUploadOpen(false);
      setNameTarget(null); setDeleteTarget(null); setDeviceOpen(false); setAboutOpen(false);
      setItems([]); setRootFolders([]); setSelected(new Set()); setState(null);
      setAuthAttempt((current) => current + 1);
    }
    window.addEventListener("sharex-auth-expired", expired);
    return () => window.removeEventListener("sharex-auth-expired", expired);
  }, []);

  const readNavigation = useCallback(() => {
    const parameters = new URLSearchParams(window.location.hash.slice(1));
    const nextTab = parameters.get("tab");
    setTab(sections.some((entry) => entry.id === nextTab) ? nextTab : "files");
    setLocation(parameters.get("location") || "");
  }, []);
  useEffect(() => {
    readNavigation();
    window.addEventListener("popstate", readNavigation);
    return () => window.removeEventListener("popstate", readNavigation);
  }, [readNavigation]);

  function navigate(nextLocation, nextTab = tab) {
    const clean = nextLocation.split("/").filter(Boolean).join("/");
    window.history.pushState(null, "", `#${new URLSearchParams({ tab: nextTab, location: clean })}`);
    setTab(nextTab);
    setLocation(clean);
    setQuery("");
  }

  const refresh = useCallback(async () => {
    listingRequest.current?.abort();
    const controller = new AbortController();
    listingRequest.current = controller;
    setLoading(true);
    setError("");
    setSelected(new Set());
    try {
      const nextState = await request("getState", {}, { signal: controller.signal });
      if (controller.signal.aborted) return;
      setState({ ...nextState, receivedAt: performance.now() });
      setConnected(nextState.connected !== false);
      if (nextState.downloadOnly && tab !== "files") { setTab("files"); setItems([]); return; }
      if (nextState.privateMode && location) { setLocation(""); return; }
      const result = await request(tab === "files" ? "listFiles" : tab === "apps" ? "listApps" : "getInstalledPlugins", tab === "files" ? { location } : {}, { signal: controller.signal });
      if (!controller.signal.aborted) {
        const entries = Array.isArray(result) ? result : result.items;
        setItems(entries);
        if (tab === "files" && !location && !nextState.privateMode) setRootFolders(entries.filter((item) => item.directory).slice(0, 8));
        setPage(0);
      }
    } catch (failure) {
      if (!controller.signal.aborted) { setError(failure.message); setItems([]); setConnected(false); }
    } finally { if (!controller.signal.aborted) setLoading(false); }
  }, [tab, location]);

  useEffect(() => {
    if (authorization === "approved") refresh();
    return () => listingRequest.current?.abort();
  }, [authorization, refresh]);

  useEffect(() => {
    if (authorization !== "approved") return;
    const controller = new AbortController();
    const timer = setInterval(async () => {
      try {
        const latest = await request("getState", {}, { signal: controller.signal });
        if (!controller.signal.aborted) {
          setConnected(latest.connected !== false);
          setState((current) => {
          if (current && (current.privateMode !== latest.privateMode || current.appsAllowed !== latest.appsAllowed
            || current.downloadOnly !== latest.downloadOnly)) setTimeout(refresh, 0);
          return { ...latest, receivedAt: performance.now() };
        });
        }
      } catch (_) { if (!controller.signal.aborted) setConnected(false); }
    }, 15000);
    return () => { controller.abort(); clearInterval(timer); };
  }, [authorization, refresh]);

  const typeLabels = useMemo(() => Object.fromEntries(Object.entries(fileTypeKeys).map(([category, key]) => [category, t(key)])), [t]);
  const typeCollator = useMemo(() => new Intl.Collator(locale, { numeric: true, sensitivity: "base" }), [locale]);
  const visibleItems = useMemo(() => {
    const result = items.filter((item) => `${item.name} ${item.package || ""} ${item.author || ""}`.toLowerCase().includes(query.toLowerCase()));
    if (tab === "files") result.sort((left, right) => compareFiles(left, right, sort, typeLabels, typeCollator));
    return result;
  }, [items, query, sort, tab, typeLabels, typeCollator]);
  const currentItems = visibleItems.slice(page * PAGE_SIZE, (page + 1) * PAGE_SIZE);
  const allSelected = currentItems.length > 0 && currentItems.every((item) => selected.has(item.location));
  const someSelected = currentItems.some((item) => selected.has(item.location));
  const crumbs = location.split("/").filter(Boolean);

  function toggleSelection(item, checked) {
    setSelected((current) => { const next = new Set(current); checked ? next.add(item.location) : next.delete(item.location); return next; });
  }
  function selectPage(checked) {
    setSelected((current) => { const next = new Set(current); currentItems.forEach((item) => checked ? next.add(item.location) : next.delete(item.location)); return next; });
  }
  function downloadUrl(locations) {
    return actionUrl("downloadFiles", { data: JSON.stringify(locations), filename: "files" });
  }
  function openItem(item) {
    if (item.directory) navigate(item.location);
    else setPreview(item);
  }
  function menuActions(item, context = false) {
    const locations = context && selected.has(item.location) ? [...selected] : [item.location];
    return <FileMenuActions context={context} item={item} locations={locations} canModify={canModify}
      onOpen={openItem} onTransfer={(mode, paths) => setTransferTarget({ mode, locations: paths, parent: location })}
      onRename={(entry) => setNameTarget({ item: entry })} onDelete={setDeleteTarget} downloadUrl={downloadUrl(locations)} />;
  }
  async function saveName(name) {
    if (!canModify) throw new Error("File changes are restricted");
    const action = nameTarget.item ? "renF" : "newF";
    const parameters = nameTarget.item ? { old_n: nameTarget.item.location, new_n: name, parent: location } : { name, parent: location };
    const message = await request(action, parameters, { json: false });
    if (/restricted/i.test(message)) throw new Error(message);
    toast.success(t(nameTarget.item ? "rename_success" : "create_folder_success"));
    refresh();
  }
  async function deleteItems(event) {
    event.preventDefault();
    if (!canModify || deleting) return;
    setDeleting(true);
    try {
      const message = await request("delFiles", { data: JSON.stringify(deleteTarget) }, { json: false });
      if (/restricted/i.test(message)) throw new Error(message);
      toast.success(t("delete_success", { count: deleteTarget.length }));
      setDeleteTarget(null);
      refresh();
    } catch (failure) { toast.error(portalMessage(t, failure.message)); }
    finally { setDeleting(false); }
  }
  function sortBy(field) { setSort((current) => ({ field, descending: current.field === field ? !current.descending : false })); setPage(0); }

  const countKey = tab === "files" ? "items_count" : tab === "apps" ? "apps_count" : "plugins_count";
  const itemCount = t(countKey, { count: visibleItems.length });

  return <div className="min-h-svh bg-background">
    {authorization !== "approved" && <header className="sticky top-0 z-20 flex min-h-18 flex-wrap items-center justify-between gap-3 border-b bg-background/95 px-4 py-3 backdrop-blur-sm sm:px-6">
      <a href="#" className="flex items-center gap-2.5" aria-label={t("sharex_home")} onClick={(event) => { event.preventDefault(); navigate("", "files"); }}>
        <img src="/sharex-logo.png" alt="" className="size-9 shrink-0 object-contain" />
        <span className="text-xl font-semibold tracking-tight">ShareX<span className="ml-2 text-xs font-normal text-muted-foreground max-sm:hidden">WEB</span></span>
      </a>
      <div className="flex items-center gap-3"><Badge variant="outline" className="gap-1.5 max-sm:hidden"><Wifi className="size-3" />{t("local_connection")}</Badge><AppearanceControls deviceTheme={state?.theme} /></div>
    </header>}

    {authorization !== "approved" ? <main className="mx-auto flex min-h-[75svh] max-w-lg items-center p-6">
      {authorization === "password" ? <PasswordGate onUnlock={() => setAuthAttempt((current) => current + 1)} /> : <>
      <NothingHere icon={authorization === "denied" ? Lock : Smartphone} title={authorization === "denied" ? t("access_denied") : authError ? t("device_unavailable") : t("connect_to_your_device")} description={authorization === "denied" ? t("your_device_declined_this_connection_start") : authError ? t(authError) : t("approve_this_browser_on_your_phone")}>
        {authorization === "waiting" && !authError ? <div className="flex items-center gap-2 text-sm text-muted-foreground" role="status"><LoaderCircle className="size-4 animate-spin" />{t("waiting_for_approval")}</div> : <Button variant="outline" onClick={() => setAuthAttempt((current) => current + 1)}><RefreshCw data-icon="inline-start" />{t("try_again")}</Button>}
      </NothingHere></>}
    </main> : <SidebarProvider>
      <Sidebar variant="inset" collapsible="icon">
        <SidebarHeader>
          <SidebarMenu><SidebarMenuItem><SidebarMenuButton size="lg" asChild>
            <a href="#" aria-label={t("sharex_home")} onClick={(event) => { event.preventDefault(); navigate("", "files"); }}>
              <img src="/sharex-logo.png" alt="" className="size-8 shrink-0 object-contain" />
              <div className="grid flex-1 text-left text-sm leading-tight"><span className="truncate font-semibold">ShareX</span><span className="truncate text-xs text-muted-foreground">{t("local_file_sharing")}</span></div>
            </a>
          </SidebarMenuButton></SidebarMenuItem></SidebarMenu>
        </SidebarHeader>
        <SidebarContent>
          <SidebarGroup><SidebarGroupLabel>{t("workspace")}</SidebarGroupLabel><SidebarGroupContent><SidebarMenu>
            {sections.filter(({ id }) => !state?.downloadOnly || id === "files").map(({ id, title, icon: Icon }) => <SidebarMenuItem key={id}><NavigationButton tooltip={t(title)} isActive={tab === id} aria-current={tab === id ? "page" : undefined} onClick={() => navigate(location, id)}><Icon /><span>{t(title)}</span></NavigationButton></SidebarMenuItem>)}
          </SidebarMenu></SidebarGroupContent></SidebarGroup>
          {!state?.privateMode && rootFolders.length > 0 && <SidebarGroup><SidebarGroupLabel>{t("storage_folders")}</SidebarGroupLabel><SidebarGroupContent><SidebarMenu>
            {rootFolders.map((folder) => <SidebarMenuItem key={folder.location}><NavigationButton tooltip={folder.name} isActive={tab === "files" && location === folder.location} onClick={() => navigate(folder.location, "files")}><Folder /><span>{folder.name}</span></NavigationButton></SidebarMenuItem>)}
          </SidebarMenu></SidebarGroupContent></SidebarGroup>}
        </SidebarContent>
        <SidebarFooter>
          <SidebarMenu><SidebarMenuItem><SidebarMenuButton tooltip={t("about_sharex")} onClick={() => setAboutOpen(true)}><Info /><span>{t("about_sharex")}</span></SidebarMenuButton></SidebarMenuItem></SidebarMenu>
          <SidebarSeparator />
          {!state?.downloadOnly && <SidebarMenu><SidebarMenuItem><SidebarMenuButton size="lg" tooltip={state?.deviceName || t("your_device")} onClick={() => setDeviceOpen(true)}>
            <Avatar className="rounded-lg"><AvatarFallback className="rounded-lg"><Smartphone className="size-4" /></AvatarFallback></Avatar>
            <div className="grid flex-1 text-left text-sm leading-tight"><span className="truncate font-medium">{state?.deviceName || t("your_device")}</span><span className="truncate text-xs text-muted-foreground">{state?.battery >= 0 ? t("battery_percent", { level: state.battery }) : t("connected")}{state?.charging ? t("charging") : ""}</span></div>
          </SidebarMenuButton></SidebarMenuItem></SidebarMenu>}
        </SidebarFooter>
        <SidebarRail />
      </Sidebar>
      <SidebarInset className="min-w-0">
        <header className="flex h-16 shrink-0 items-center justify-between gap-3 border-b px-4 sm:px-6">
          <div className="flex min-w-0 items-center gap-3"><SidebarTrigger /><Separator orientation="vertical" className="h-4" /><Breadcrumb><BreadcrumbList><BreadcrumbItem className="hidden sm:block"><BreadcrumbLink href="#" onClick={(event) => { event.preventDefault(); navigate("", "files"); }}>{t("my_device")}</BreadcrumbLink></BreadcrumbItem><BreadcrumbSeparator className="hidden sm:block" /><BreadcrumbItem><BreadcrumbPage>{sectionTitle}</BreadcrumbPage></BreadcrumbItem></BreadcrumbList></Breadcrumb></div>
          <div className="flex items-center gap-3"><Badge variant="outline" className="gap-1.5 max-sm:hidden"><Wifi className="size-3" />{connected ? t("connected") : t("disconnected")}</Badge><AppearanceControls deviceTheme={state?.theme} /></div>
        </header>
        <div className="flex flex-1 flex-col p-4 sm:p-6 lg:p-8">
        <div className="mx-auto flex w-full max-w-6xl flex-col gap-6">
          <div className="flex flex-wrap items-start justify-between gap-4">
            <div><h1 className="text-2xl font-semibold tracking-tight">{sectionTitle}</h1><p className="mt-2 text-sm text-muted-foreground">{state?.privateMode && tab === "files" ? t("files_shared_with_you_by_your") : t(section.description)}</p></div>
            <div className="flex flex-wrap items-center gap-2">
              {tab === "files" && <div role="group" aria-label={t("file_view")} className="flex items-center gap-1"><Button variant={viewMode === "list" ? "secondary" : "outline"} size="icon" aria-label={t("list_view")} aria-pressed={viewMode === "list"} onClick={() => changeView("list")}><List /></Button><Button variant={viewMode === "grid" ? "secondary" : "outline"} size="icon" aria-label={t("grid_view")} aria-pressed={viewMode === "grid"} onClick={() => changeView("grid")}><LayoutGrid /></Button></div>}
              <Button variant="outline" size="icon" onClick={refresh} disabled={loading} aria-label={t("refresh")}><RefreshCw className={cn(loading && "animate-spin")} /></Button>
              {tab === "files" && !state?.downloadOnly && <><Button variant="outline" aria-label={t("new_folder")} onClick={() => setNameTarget({})} disabled={!canModify || loading}><FolderPlus data-icon="inline-start" /><span className="max-sm:hidden">{t("new_folder")}</span></Button><Button onClick={() => setUploadOpen(true)} disabled={!canUpload}><Upload data-icon="inline-start" />{t("upload_files")}</Button></>}
            </div>
          </div>

          {state?.downloadOnly && <Alert><Lock /><AlertTitle>{t("download_only_access")}</AlertTitle><AlertDescription>{t("you_can_browse_and_download_shared_files")}</AlertDescription></Alert>}
          {state?.privateMode && !state.downloadOnly && tab === "files" && <Alert><ShieldCheck /><AlertTitle>{t("private_sharing")}</AlertTitle><AlertDescription>{t("only_shared_files_are_visible_uploads")}</AlertDescription></Alert>}
          {state?.restrictModify && !state.downloadOnly && !state.privateMode && tab === "files" && <Alert><Lock /><AlertTitle>{t("file_changes_restricted")}</AlertTitle><AlertDescription>{t("you_can_browse_download_and_upload")}</AlertDescription></Alert>}

          <div className="flex flex-wrap items-center justify-between gap-3">
            {tab === "files" && !state?.privateMode ? <nav aria-label={t("folder_path")} className="flex min-w-0 flex-wrap items-center gap-1">
              <Button variant="ghost" size="icon-sm" aria-label={t("parent_folder")} disabled={!location || loading} onClick={() => navigate(parentLocation(location))}><ArrowUpLeft /></Button>
              <Button variant="ghost" size="sm" disabled={loading} onClick={() => navigate("")}><HardDrive data-icon="inline-start" />{t("storage")}</Button>
              {crumbs.map((crumb, index) => <span key={index} className="flex min-w-0 items-center gap-1"><ChevronRight className="size-3 text-muted-foreground" /><Button variant="ghost" size="sm" className="max-w-44" disabled={loading} onClick={() => navigate(crumbs.slice(0, index + 1).join("/"))}><span className="truncate">{crumb}</span></Button></span>)}
            </nav> : <Badge variant="secondary">{tab === "files" ? t("shared_with_you") : t(countKey, { count: items.length })}</Badge>}
            <InputGroup className="w-full sm:w-72"><InputGroupAddon><Search /></InputGroupAddon><InputGroupInput aria-label={t("search_section", { section: sectionTitle })} placeholder={t("search_placeholder", { section: sectionTitle })} value={query} onChange={(event) => { setQuery(event.target.value); setPage(0); }} /></InputGroup>
          </div>

          {selected.size > 0 && tab === "files" && <div role="toolbar" aria-label={t("selected_file_actions")} className="sticky top-3 z-20 flex flex-wrap items-center gap-2 rounded-lg border bg-secondary px-3 py-2 shadow-sm"><Check className="size-4" /><span className="mr-auto text-sm">{t("selected_count", { count: selected.size })}</span><Button variant="outline" size="sm" asChild><a href={downloadUrl([...selected])} download><Download data-icon="inline-start" />{t("download")}</a></Button><Button variant="outline" size="sm" disabled={!canModify} onClick={() => setTransferTarget({ mode: "copy", locations: [...selected], parent: location })}><Copy data-icon="inline-start" />{t("copy")}</Button><Button variant="outline" size="sm" disabled={!canModify} onClick={() => setTransferTarget({ mode: "move", locations: [...selected], parent: location })}><FolderInput data-icon="inline-start" />{t("move")}</Button><Button variant="ghost" size="sm" disabled={!canModify} onClick={() => setDeleteTarget([...selected])}><Trash2 data-icon="inline-start" />{t("delete")}</Button><Button variant="ghost" size="icon-sm" aria-label={t("clear_selection")} onClick={() => setSelected(new Set())}><X /></Button></div>}

          {error && <Alert variant="destructive"><Info /><AlertTitle>{t("could_not_load_section", { section: sectionTitle })}</AlertTitle><AlertDescription className="flex flex-col items-start gap-3">{portalMessage(t, error)}<Button variant="outline" size="sm" onClick={refresh}>{t("retry")}</Button></AlertDescription></Alert>}

          <div className={cn("min-h-80 rounded-lg border transition-colors", dragging && "bg-accent")}
            onDragOver={(event) => { if (tab === "files" && event.dataTransfer.types.includes("Files")) { event.preventDefault(); setDragging(Boolean(canUpload)); } }}
            onDragLeave={(event) => { if (!event.currentTarget.contains(event.relatedTarget)) setDragging(false); }}
            onDrop={(event) => { event.preventDefault(); setDragging(false); if (canUpload && tab === "files" && event.dataTransfer.files.length) { setDroppedFiles(Array.from(event.dataTransfer.files)); setUploadOpen(true); } }}>
            {loading ? <div className="flex flex-col gap-5 p-6" aria-label={t("loading_items")} role="status">{Array.from({ length: 6 }, (_, index) => <div key={index} className="flex items-center gap-4"><Skeleton className="size-9 rounded" /><Skeleton className="h-4 flex-1" /><Skeleton className="h-4 w-16" /></div>)}</div> : <>
              {tab === "files" && <section aria-label={t("files")} className="workspace-enter">
                {viewMode === "list" && visibleItems.length > 0 && <div className="border-b p-3 md:hidden"><FileSort sort={sort} onSort={sortBy} /></div>}
                {visibleItems.length ? (viewMode === "grid" ? <div className="flex flex-col gap-3 p-3"><div className="flex items-center justify-between gap-2 px-1"><Checkbox aria-label={t("select_all_visible_files")} checked={allSelected ? true : someSelected ? "indeterminate" : false} onCheckedChange={selectPage} /><FileSort sort={sort} onSort={sortBy} /></div><div role="list" aria-label={t("files_grid")} className="grid grid-cols-2 gap-3 sm:grid-cols-3 lg:grid-cols-4">{currentItems.map((item) => <ContextMenu key={item.location}><ContextMenuTrigger asChild><div role="listitem" className={cn("flex min-w-0 flex-col rounded-lg border p-3", selected.has(item.location) && "bg-accent")} onContextMenu={() => { if (!selected.has(item.location)) setSelected(new Set([item.location])); }}><div className="flex items-center justify-between"><Checkbox aria-label={t("select_item", { name: item.name })} checked={selected.has(item.location)} onCheckedChange={(checked) => toggleSelection(item, checked)} /><DropdownMenu><DropdownMenuTrigger asChild><Button variant="ghost" size="icon-sm" aria-label={t("actions_for_item", { name: item.name })}><MoreHorizontal /></Button></DropdownMenuTrigger><DropdownMenuContent align="end">{menuActions(item)}</DropdownMenuContent></DropdownMenu></div><button type="button" onClick={() => openItem(item)} className="flex min-w-0 flex-1 flex-col items-center gap-3 rounded-md py-3 text-center hover:bg-muted focus-visible:outline-2 focus-visible:outline-ring" aria-label={item.name}><div className="flex h-24 items-center justify-center"><ItemIcon item={item} large /></div><span className="w-full truncate text-sm font-medium" title={item.name}>{item.name}</span><span className="text-xs text-muted-foreground">{item.directory || sort.field === "type" ? typeLabels[fileCategory(item)] : formatSize(item.size)}</span></button></div></ContextMenuTrigger><ContextMenuContent>{menuActions(item, true)}</ContextMenuContent></ContextMenu>)}</div></div> : <Table><TableHeader><TableRow><TableHead className="w-12 pl-5"><Checkbox aria-label={t("select_all_visible_files")} checked={allSelected ? true : someSelected ? "indeterminate" : false} onCheckedChange={selectPage} /></TableHead><TableHead aria-sort={sort.field === "name" ? (sort.descending ? "descending" : "ascending") : "none"}><SortButton field="name" sort={sort} onSort={sortBy}>{t("name")}</SortButton></TableHead><TableHead className="hidden w-28 md:table-cell" aria-sort={sort.field === "type" ? (sort.descending ? "descending" : "ascending") : "none"}><SortButton field="type" sort={sort} onSort={sortBy}>{t("type")}</SortButton></TableHead><TableHead className="w-28" aria-sort={sort.field === "size" ? (sort.descending ? "descending" : "ascending") : "none"}><SortButton field="size" sort={sort} onSort={sortBy}>{t("size")}</SortButton></TableHead><TableHead className="hidden w-40 md:table-cell" aria-sort={sort.field === "modified" ? (sort.descending ? "descending" : "ascending") : "none"}><SortButton field="modified" sort={sort} onSort={sortBy}>{t("modified")}</SortButton></TableHead><TableHead className="w-12"><span className="sr-only">{t("actions")}</span></TableHead></TableRow></TableHeader>
                  <TableBody>{currentItems.map((item) => <ContextMenu key={item.location}><ContextMenuTrigger asChild><TableRow data-state={selected.has(item.location) ? "selected" : undefined} onContextMenu={() => { if (!selected.has(item.location)) setSelected(new Set([item.location])); }}>
                    <TableCell className="pl-5"><Checkbox aria-label={t("select_item", { name: item.name })} checked={selected.has(item.location)} onCheckedChange={(checked) => toggleSelection(item, checked)} /></TableCell>
                    <TableCell><div className="flex min-w-0 items-center gap-3 py-1"><div className="flex size-9 shrink-0 items-center justify-center"><ItemIcon item={item} /></div><Button variant="ghost" className="min-w-0 max-w-[40vw] justify-start px-2 sm:max-w-none" onClick={() => openItem(item)}><span className="truncate">{item.name}</span></Button>{item.hidden && <Badge variant="outline" className="hidden sm:inline-flex">{t("hidden")}</Badge>}</div></TableCell>
                    <TableCell className="hidden text-xs text-muted-foreground md:table-cell">{typeLabels[fileCategory(item)]}</TableCell><TableCell className="text-muted-foreground">{item.directory ? "—" : formatSize(item.size)}</TableCell><TableCell className="hidden text-xs text-muted-foreground md:table-cell">{item.modified ? new Date(item.modified).toLocaleDateString(locale, { day: "numeric", month: "short", year: "numeric" }) : "—"}</TableCell>
                    <TableCell><DropdownMenu><DropdownMenuTrigger asChild><Button variant="ghost" size="icon-sm" aria-label={t("actions_for_item", { name: item.name })}><MoreHorizontal /></Button></DropdownMenuTrigger><DropdownMenuContent align="end">{menuActions(item)}</DropdownMenuContent></DropdownMenu></TableCell>
                  </TableRow></ContextMenuTrigger><ContextMenuContent>{menuActions(item, true)}</ContextMenuContent></ContextMenu>)}</TableBody></Table>) : <NothingHere title={query ? t("no_matching_files") : state?.privateMode ? t("no_files_shared_yet") : t("this_folder_is_empty")} description={query ? t("try_another_file_name") : state?.privateMode ? t("choose_files_to_share_on_your") : canUpload ? t("upload_files_here_or_drag_them") : undefined}>{!query && canUpload && !state?.privateMode && <Button variant="outline" onClick={() => setUploadOpen(true)}><Upload data-icon="inline-start" />{t("upload_files")}</Button>}</NothingHere>}
              </section>}
              {tab === "apps" && <section aria-label={t("apps")} className="workspace-enter">
                {!state?.appsAllowed ? <NothingHere icon={Lock} title={t("app_sharing_is_disabled")} description={t("enable_app_access_in_sharex_settings")} /> : visibleItems.length ? <Table><TableHeader><TableRow><TableHead className="pl-6">{t("app")}</TableHead><TableHead>{t("size")}</TableHead><TableHead className="pr-6 text-right">{t("download")}</TableHead></TableRow></TableHeader><TableBody>{currentItems.map((item) => <TableRow key={item.package}><TableCell className="pl-6"><div className="flex items-center gap-3 py-2"><img src={item.icon} alt="" loading="lazy" className="size-10 rounded-lg" /><div className="min-w-0"><p className="font-medium">{item.name}</p><p className="max-w-[45vw] truncate text-xs text-muted-foreground">{item.package}</p></div></div></TableCell><TableCell className="text-muted-foreground">{formatSize(item.size)}</TableCell><TableCell className="pr-6 text-right"><Button variant="outline" size="sm" asChild><a href={actionUrl("getApp", { pkg: item.package })} target="_blank" rel="noreferrer"><Download data-icon="inline-start" /><span className="max-sm:hidden">APK</span></a></Button></TableCell></TableRow>)}</TableBody></Table> : <NothingHere icon={Package} title={query ? t("no_matching_apps") : t("no_apps_available")} description={query ? t("try_another_app_name") : t("user_installed_apps_will_appear_here")} />}
              </section>}
              {tab === "plugins" && <section aria-label={t("plugins")} className="workspace-enter">
                {visibleItems.length ? <div className="flex flex-col divide-y">{currentItems.map((item) => <div key={item.uid} className="flex flex-wrap items-center gap-4 p-6"><div className="flex size-10 items-center justify-center rounded-lg bg-secondary"><Plug className="size-5" /></div><div className="min-w-0 flex-1"><div className="flex flex-wrap items-center gap-2"><h2 className="font-medium">{item.name}</h2><Badge variant="secondary">{item.version}</Badge></div><p className="mt-1 text-xs text-muted-foreground">{t("plugin_by", { author: item.author })}</p><p className="mt-2 text-sm text-muted-foreground">{item.description}</p></div><Button variant="outline" size="sm" asChild><a href={`/SharexApp/${encodeURIComponent(item.uid)}/`} target="_blank" rel="noreferrer">{t("open")}<ExternalLink data-icon="inline-end" /></a></Button></div>)}</div> : <NothingHere icon={Plug} title={query ? t("no_matching_plugins") : t("no_plugins_enabled")} description={query ? t("try_another_plugin_name") : t("install_and_enable_plugins_in_sharex")} />}
              </section>}
            </>}
          </div>
          <div className="flex items-center justify-between gap-3 text-xs text-muted-foreground"><span>{query ? t("matching_items", { items: itemCount, query }) : itemCount}</span><div className="flex items-center gap-2">{visibleItems.length > PAGE_SIZE && <><span>{t("page_of", { page: page + 1, pages: Math.ceil(visibleItems.length / PAGE_SIZE) })}</span><Button variant="outline" size="icon-sm" aria-label={t("previous_page")} disabled={!page} onClick={() => setPage((current) => current - 1)}><ChevronLeft /></Button><Button variant="outline" size="icon-sm" aria-label={t("next_page")} disabled={(page + 1) * PAGE_SIZE >= visibleItems.length} onClick={() => setPage((current) => current + 1)}><ChevronRight /></Button></>}<span className="hidden sm:inline">{t("shared_directly_from_your_device")}</span></div></div>
          <div className="flex items-center justify-between text-xs text-muted-foreground lg:hidden"><Button variant="ghost" size="sm" onClick={() => setDeviceOpen(true)}>{state?.deviceName}{state?.battery >= 0 ? ` · ${t("battery_percent", { level: state.battery })}` : ""}</Button><Button variant="ghost" size="sm" onClick={() => setAboutOpen(true)}>{t("about")}</Button></div>
        </div>
        </div>
      </SidebarInset>
    </SidebarProvider>}

    <TransferDialog target={transferTarget} onClose={() => setTransferTarget(null)} canModify={canModify} onComplete={(message) => { if (message) toast.success(message); refresh(); }} />
    <UploadDialog open={Boolean(canUpload && uploadOpen)} onOpenChange={setUploadOpen} location={location} privateMode={state?.privateMode} droppedFiles={droppedFiles} onComplete={refresh} />
    <NameDialog target={nameTarget} onClose={() => setNameTarget(null)} onSave={saveName} />
    <AlertDialog open={!!deleteTarget} onOpenChange={(open) => { if (!open && !deleting) setDeleteTarget(null); }}><AlertDialogContent><AlertDialogHeader><AlertDialogTitle>{t("delete_count", { count: deleteTarget?.length ?? 0 })}</AlertDialogTitle><AlertDialogDescription>{t("this_permanently_removes_the_selected_files")}</AlertDialogDescription></AlertDialogHeader><AlertDialogFooter><AlertDialogCancel disabled={deleting}>{t("cancel")}</AlertDialogCancel><AlertDialogAction variant="destructive" disabled={deleting || !canModify} onClick={deleteItems}>{deleting && <LoaderCircle className="animate-spin" data-icon="inline-start" />}{t("delete")}</AlertDialogAction></AlertDialogFooter></AlertDialogContent></AlertDialog>
    <FilePreview item={preview} onClose={() => setPreview(null)} downloadUrl={downloadUrl(preview ? [preview.location] : [])} />
    <Dialog open={aboutOpen} onOpenChange={setAboutOpen}><DialogContent><DialogHeader><DialogTitle>ShareX</DialogTitle><DialogDescription>{t("file_sharing_simplified")}</DialogDescription></DialogHeader><p className="text-sm">{t("send_and_receive_files_directly_over")}</p><p className="text-sm">{t("built_by_akansh_sirohi")}</p><p className="text-xs text-muted-foreground">{t("web_ui_version", { version: state?.webVersion ? webVersion(state.webVersion) : t("unavailable") })}</p><Button variant="outline" asChild><a href="https://github.com/akanshSirohi/ShareX" target="_blank" rel="noreferrer">{t("source_code")}<ExternalLink data-icon="inline-end" /></a></Button></DialogContent></Dialog>
    <DeviceDialog open={!state?.downloadOnly && deviceOpen} onOpenChange={setDeviceOpen} state={state} connected={connected} />
    <Toaster closeButton containerAriaLabel={t("notifications")} toastOptions={{ closeButtonAriaLabel: t("close_notification"), style: { background: "var(--popover)", color: "var(--popover-foreground)", borderColor: "var(--border)" } }} />
  </div>;
}
