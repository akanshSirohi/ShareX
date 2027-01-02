// The Android API also serves older clients, so keep its response bodies compatible.
const keys = new Map([
  ["Access denied", "access_denied"],
  ["Authentication required", "authentication_required"],
  ["Browser approval required", "browser_approval_required"],
  ["Incorrect password", "incorrect_password"],
  ["Too many attempts. Try again in a minute.", "password_rate_limited"],
  ["File deletion is restricted!", "file_changes_are_restricted_on_this"],
  ["File/Folder modification restricted!", "file_changes_are_restricted_on_this"],
  ["File changes are restricted", "file_changes_are_restricted_on_this"],
  ["Can't read this location!", "location_unreadable"],
  ["Folder browsing is restricted", "folder_browsing_restricted"],
  ["File not found", "file_not_found"],
  ["Folder not found", "folder_not_found"],
  ["Cannot delete storage root", "cannot_delete_storage_root"],
  ["Cannot rename storage root", "cannot_rename_storage_root"],
  ["Unable to rename file or folder", "rename_failed"],
  ["Unable to create folder", "create_folder_failed"],
  ["File operations are busy. Try again shortly.", "file_operations_busy"],
  ["Operation not found", "operation_not_found"],
  ["Request failed", "request_failed"],
  ["Malformed request", "malformed_request"],
  ["Upload is too large. Maximum file payload is 10 GiB.", "upload_too_large"],
  ["Insufficient storage for upload", "upload_no_space"],
  ["Upload storage is busy. Try again after other uploads finish.", "upload_busy"],
  ["Password request too large", "password_request_too_large"],
  ["Invalid password request", "invalid_password_request"],
  ["Invalid operation", "invalid_file_operation"],
  ["No files selected", "no_files_selected"],
  ["Destination must be a folder", "destination_must_be_folder"],
  ["Invalid source", "invalid_transfer_source"],
  ["Cannot place a folder inside itself", "destination_inside_source"],
  ["Destination is inside source", "destination_inside_source"],
  ["Items are already in this folder", "items_already_in_folder"],
  ["Cannot create destination folder", "destination_creation_failed"],
  ["An item with this name already exists at the destination", "destination_name_exists"],
  ["Cannot choose a destination name", "destination_name_failed"],
  ["Symbolic links are not supported", "symbolic_links_unsupported"],
]);

export function portalMessage(t, message) {
  const key = keys.get(message);
  if (key) return t(key);
  const separator = message.lastIndexOf(": ");
  if (separator !== -1) {
    const detail = keys.get(message.slice(separator + 2));
    if (detail) return t("file_operation_error", { name: message.slice(0, separator), error: t(detail) });
  }
  const status = /^Request failed \((\d+)\)$/.exec(message);
  return status ? t("request_failed_status", { status: status[1] }) : message;
}
