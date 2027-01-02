"use client";

import { useI18n } from "@/lib/i18n-provider";
import { Copy, Download, FolderInput, FolderOpen, Pencil, Trash2 } from "lucide-react";
import { ContextMenuGroup, ContextMenuItem, ContextMenuSeparator } from "@/components/ui/context-menu";
import { DropdownMenuGroup, DropdownMenuItem, DropdownMenuSeparator } from "@/components/ui/dropdown-menu";

// Both menus share actions and permission rules. Context actions respect a multi-selection.
export function FileMenuActions({ context = false, item, locations, canModify, onOpen, onTransfer, onRename, onDelete, downloadUrl }) {
  const { t } = useI18n();
  const Group = context ? ContextMenuGroup : DropdownMenuGroup;
  const Item = context ? ContextMenuItem : DropdownMenuItem;
  const Separator = context ? ContextMenuSeparator : DropdownMenuSeparator;
  const multiple = locations.length > 1;
  return <>
    <Group><Item onSelect={() => onOpen(item)}><FolderOpen />{item.directory ? t("open") : t("preview")}</Item><Item asChild><a href={downloadUrl} download><Download />{multiple ? t("download_count", { count: locations.length }) : t("download")}</a></Item></Group>
    <Separator />
    <Group><Item disabled={!canModify} onSelect={() => onTransfer("copy", locations)}><Copy />{t("copy_to")}</Item><Item disabled={!canModify} onSelect={() => onTransfer("move", locations)}><FolderInput />{t("move_to")}</Item><Item disabled={!canModify || multiple} onSelect={() => onRename(item)}><Pencil />{t("rename")}</Item><Item variant="destructive" disabled={!canModify} onSelect={() => onDelete(locations)}><Trash2 />{t("delete")}</Item></Group>
  </>;
}
