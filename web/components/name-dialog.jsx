"use client";

import { useI18n } from "@/lib/i18n-provider";
import { portalMessage } from "@/lib/portal-messages";
import { useEffect, useState } from "react";
import { LoaderCircle } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle, DialogFooter } from "@/components/ui/dialog";
import { Field, FieldGroup, FieldLabel, FieldError } from "@/components/ui/field";
import { Input } from "@/components/ui/input";
import { validName } from "@/lib/api";

export function NameDialog({ target, onClose, onSave }) {
  const { t } = useI18n();
  const [name, setName] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  useEffect(() => { setName(target?.item?.name || ""); setError(""); }, [target]);
  async function save(event) {
    event.preventDefault();
    if (!validName(name)) { setError("enter_a_name_without_slashes_or"); return; }
    setBusy(true);
    try { await onSave(name.trim()); onClose(); }
    catch (failure) { setError(failure.message); }
    finally { setBusy(false); }
  }
  return <Dialog open={!!target} onOpenChange={(open) => { if (!open && !busy) onClose(); }}>
    <DialogContent>
      <DialogHeader><DialogTitle>{target?.item ? t("rename") : t("new_folder")}</DialogTitle><DialogDescription>{target?.item ? t("change_the_name_on_your_device") : t("create_a_folder_in_this_location")}</DialogDescription></DialogHeader>
      <form onSubmit={save} className="flex flex-col gap-6">
        <FieldGroup><Field data-invalid={!!error}><FieldLabel htmlFor="item-name">{t("name")}</FieldLabel><Input id="item-name" value={name} onChange={(event) => { setName(event.target.value); setError(""); }} aria-invalid={!!error} autoFocus disabled={busy} />{error && <FieldError>{error === "enter_a_name_without_slashes_or" ? t(error) : portalMessage(t, error)}</FieldError>}</Field></FieldGroup>
        <DialogFooter><Button type="button" variant="outline" disabled={busy} onClick={onClose}>{t("cancel")}</Button><Button type="submit" disabled={busy || !name.trim()}>{busy && <LoaderCircle className="animate-spin" data-icon="inline-start" />} {target?.item ? t("save_name") : t("create_folder")}</Button></DialogFooter>
      </form>
    </DialogContent>
  </Dialog>;
}
