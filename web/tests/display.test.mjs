import { test } from "node:test";
import assert from "node:assert/strict";
import { webVersion, sessionDuration, fileCategory, compareFiles } from "../lib/display.js";
test("folder versions are readable and session duration handles rollover", () => {
 assert.equal(webVersion("sharex_web_v4_2"), "v4.2");
 assert.equal(webVersion("sharex_web_v4_6"), "v4.6");
 assert.equal(webVersion(null), "Unavailable");
 assert.equal(sessionDuration(3661000), "1h 1m 1s");
 assert.equal(sessionDuration(0), "0s");
});
test("file icons use MIME or extension and keep folders distinct", () => {
 assert.equal(fileCategory({name:"unknown",mime:"video/mp4"}), "video");
 assert.equal(fileCategory({name:"report.pdf",mime:"application/octet-stream"}), "pdf");
 assert.equal(fileCategory({name:"clip.mp4"}), "video");
 assert.equal(fileCategory({name:"data.xlsx"}), "spreadsheet");
 assert.equal(fileCategory({name:"archive.zip"}), "archive");
 assert.equal(fileCategory({name:"album.mp4",directory:true}), "folder");
 assert.equal(fileCategory({name:"unrecognized.bin"}), "file");
});

test("type sort keeps folders first and uses natural filename order inside each type", () => {
 const items = [
  { name: "Photo 10.jpg", directory: false },
  { name: "Meeting", mime: "audio/ogg", directory: false },
  { name: "Old photos", directory: true },
  { name: "data.unknown", directory: false },
  { name: "Photo 2.png", directory: false },
  { name: "Report.PDF", directory: false },
 ];
 const labels = { folder: "Folder", image: "Image", audio: "Audio", pdf: "PDF", file: "Other file" };
 const collator = new Intl.Collator("en", { numeric: true, sensitivity: "base" });
 const names = (descending) => [...items]
  .sort((left, right) => compareFiles(left, right, { field: "type", descending }, labels, collator))
  .map((item) => item.name);
 assert.deepEqual(names(false), ["Old photos", "Meeting", "Photo 2.png", "Photo 10.jpg", "data.unknown", "Report.PDF"]);
 assert.deepEqual(names(true), ["Old photos", "Report.PDF", "data.unknown", "Photo 2.png", "Photo 10.jpg", "Meeting"]);
});
