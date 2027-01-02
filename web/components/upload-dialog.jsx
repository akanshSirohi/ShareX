"use client";

import { useI18n } from "@/lib/i18n-provider";
import { portalMessage } from "@/lib/portal-messages";
import { useEffect, useRef, useState } from "react";
import { Upload, X, File, LoaderCircle } from "lucide-react";
import { toast } from "sonner";
import { Button } from "@/components/ui/button";
import { Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle, DialogFooter } from "@/components/ui/dialog";
import { Progress } from "@/components/ui/progress";
import { Field, FieldGroup, FieldLabel } from "@/components/ui/field";
import { Input } from "@/components/ui/input";
import { cn } from "@/lib/utils";

export function UploadDialog({ open, onOpenChange, location, privateMode, droppedFiles, onComplete }) {
  const { t, formatSize } = useI18n();
  const [files, setFiles] = useState([]);
  const [transfer, setTransfer] = useState(null);
  const [dragging, setDragging] = useState(false);
  const xhrRef = useRef(null);
  const inputRef = useRef(null);
  useEffect(() => { if (droppedFiles?.length) setFiles(Array.from(droppedFiles)); }, [droppedFiles]);
  useEffect(() => () => xhrRef.current?.abort(), []);

  function addFiles(incoming) {
    setFiles((current) => {
      const merged = [...current];
      for (const file of incoming) {
        if (!merged.some((item) => item.name === file.name && item.size === file.size && item.lastModified === file.lastModified)) merged.push(file);
      }
      return merged;
    });
  }

  function upload() {
    if (!files.length || xhrRef.current) return;
    const form = new FormData();
    files.forEach((file, index) => form.append(`file_${index}`, file, file.name));
    const xhr = new XMLHttpRequest();
    xhrRef.current = xhr;
    const started = performance.now();
    setTransfer({ percent: 0, loaded: 0, speed: 0 });
    xhr.open("POST", `/ShareX/uploadFile?${new URLSearchParams({ location })}`);
    xhr.upload.onprogress = (event) => {
      if (event.lengthComputable) setTransfer({ percent: event.loaded * 100 / event.total, loaded: event.loaded, speed: event.loaded / Math.max((performance.now() - started) / 1000, 0.1) });
    };
    const finish = () => { xhrRef.current = null; setTransfer(null); };
    xhr.onload = () => {
      finish();
      if (xhr.status >= 200 && xhr.status < 300) {
        const count = Number(/^\d+/.exec(xhr.responseText)?.[0] ?? files.length);
        toast.success(t("upload_success", { count }));
        setFiles([]);
        if (inputRef.current) inputRef.current.value = "";
        onComplete();
        onOpenChange(false);
      } else toast.error(portalMessage(t, xhr.responseText) || t("upload_failed_try_again"));
    };
    xhr.onerror = () => { finish(); toast.error(t("connection_lost_try_uploading_again")); };
    xhr.onabort = () => { finish(); toast(t("upload_cancelled")); };
    xhr.send(form);
  }

  const destination = [t("storage"), privateMode ? "ShareX" : location.split("/").join(" / ")].filter(Boolean).join(" / ");
  return <Dialog open={open} onOpenChange={(value) => { if (!xhrRef.current) onOpenChange(value); }}>
    <DialogContent className="sm:max-w-lg" onEscapeKeyDown={(event) => { if (transfer) event.preventDefault(); }} onInteractOutside={(event) => { if (transfer) event.preventDefault(); }}>
      <DialogHeader><DialogTitle>{t("upload_files")}</DialogTitle><DialogDescription>{t("upload_destination", { destination })}</DialogDescription></DialogHeader>
      <FieldGroup>
        <Field data-disabled={!!transfer}>
          <FieldLabel htmlFor="upload-files" className={cn("flex min-h-36 cursor-pointer flex-col items-center justify-center gap-3 rounded-lg border border-dashed p-6 transition-colors", dragging && "bg-accent", transfer && "pointer-events-none")}
            onDragOver={(event) => { event.preventDefault(); if (!transfer) setDragging(true); }}
            onDragLeave={() => setDragging(false)}
            onDrop={(event) => { event.preventDefault(); setDragging(false); if (!transfer) addFiles(event.dataTransfer.files); }}>
            <Upload className="size-6" /><span>{t("drop_files_here_or_choose_files")}</span><span className="text-xs text-muted-foreground">{t("multiple_files_supported")}</span>
          </FieldLabel>
          <Input ref={inputRef} id="upload-files" type="file" multiple className="sr-only" disabled={!!transfer} onChange={(event) => addFiles(event.target.files)} />
        </Field>
      </FieldGroup>
      {files.length > 0 && <div className="flex max-h-48 flex-col gap-2 overflow-y-auto">
        {files.map((file, index) => <div key={`${file.name}-${index}`} className="flex items-center gap-3 text-sm"><File className="size-4 shrink-0 text-muted-foreground" /><span className="min-w-0 flex-1 truncate">{file.name}</span><span className="text-xs text-muted-foreground">{formatSize(file.size)}</span><Button variant="ghost" size="icon" disabled={!!transfer} aria-label={t("remove_file", { name: file.name })} onClick={() => setFiles((current) => current.filter((_, item) => item !== index))}><X /></Button></div>)}
      </div>}
      {transfer && <div className="flex flex-col gap-3" role="status" aria-live="polite">
        <Progress value={transfer.percent} aria-label={t("upload_progress")} />
        <div className="flex justify-between text-xs text-muted-foreground"><span>{transfer.percent >= 100 ? t("saving_on_device") : t("percent_uploaded", { percent: Math.round(transfer.percent) })}</span><span>{formatSize(transfer.loaded)} · {formatSize(transfer.speed)}{t("s")}</span></div>
      </div>}
      <DialogFooter className="items-center">
        <span className="mr-auto text-xs text-muted-foreground">{t("upload_files_size", { count: files.length, size: formatSize(files.reduce((total, file) => total + file.size, 0)) })}</span>
        {transfer ? <Button variant="outline" onClick={() => xhrRef.current?.abort()}>{t("cancel_upload")}</Button> : <Button onClick={upload} disabled={!files.length}><Upload data-icon="inline-start" />{t("upload")}</Button>}
      </DialogFooter>
    </DialogContent>
  </Dialog>;
}
