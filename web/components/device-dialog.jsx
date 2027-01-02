"use client";

import { useI18n } from "@/lib/i18n-provider";
import { useEffect, useState } from "react";
import { Battery, HardDrive, Timer, Wifi, WifiOff } from "lucide-react";
import { Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Badge } from "@/components/ui/badge";
import { sessionDuration } from "@/lib/display";

export function DeviceDialog({ open, onOpenChange, state, connected }) {
  const { t, formatSize } = useI18n();
  const [now, setNow] = useState(0);
  useEffect(() => {
    if (!open) return;
    setNow(performance.now());
    const timer = setInterval(() => setNow(performance.now()), 1000);
    return () => clearInterval(timer);
  }, [open]);
  const elapsed = connected ? (state?.sessionElapsedMs || 0) + Math.max(0, now - (state?.receivedAt || now)) : 0;
  const total = state?.storageTotal || 0;
  const used = state?.storageUsed || 0;
  const percent = total ? Math.min(100, Math.round(used / total * 100)) : 0;
  const ConnectionIcon = connected ? Wifi : WifiOff;
  return <Dialog open={open} onOpenChange={onOpenChange}><DialogContent>
    <DialogHeader><DialogTitle>{state?.deviceName || t("your_device")}</DialogTitle><DialogDescription>{t("current_sharing_session_and_device_status")}</DialogDescription></DialogHeader>
    <Badge variant="outline" className="w-fit gap-2"><ConnectionIcon className="size-3" />{connected ? t("connected") : t("disconnected")}</Badge>
    {!connected && <p className="text-sm text-muted-foreground">{t("device_unavailable_storage_and_battery_show")}</p>}
    <div className="flex flex-col gap-3"><div className="flex items-center gap-2 text-sm font-medium"><HardDrive className="size-4" />{t("shared_storage")}</div>
      {total ? <><div role="progressbar" aria-label={t("storage_used")} aria-valuenow={percent} aria-valuemin={0} aria-valuemax={100} className="h-2 overflow-hidden rounded-full bg-muted"><div className="h-full bg-primary" style={{width:`${percent}%`}} /></div><div className="flex justify-between gap-3 text-sm"><span>{t("storage_used_percent", { size: formatSize(used), percent })}</span><span className="text-muted-foreground">{t("storage_free", { size: formatSize(state.storageFree) })}</span></div><p className="text-xs text-muted-foreground">{t("storage_total", { size: formatSize(total) })}</p></> : <p className="text-sm text-muted-foreground">{t("storage_information_unavailable")}</p>}
    </div>
    <div className="flex items-center justify-between gap-3 border-t pt-4 text-sm"><span className="flex items-center gap-2"><Battery className="size-4" />{t("battery")}</span><span>{state?.battery >= 0 ? (state.charging ? t("battery_charging", { level: state.battery }) : t("battery_on_battery", { level: state.battery })) : t("unavailable")}</span></div>
    <div className="flex items-center justify-between gap-3 border-t pt-4 text-sm"><span className="flex items-center gap-2"><Timer className="size-4" />{t("session_running")}</span><span>{connected ? sessionDuration(elapsed) : t("sharing_unavailable")}</span></div>
    <p className="text-xs text-muted-foreground">{t("session_duration_resets_when_sharex_sharing")}</p>
  </DialogContent></Dialog>;
}
