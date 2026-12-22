// API publique du moteur Takeout.
export { readParts, type TarEntry } from "./reader.js";
export { parseSidecar, sidecarNameFor, dateFromFilename, Pairer, type Sidecar } from "./metadata.js";
export { readDateGps, applyMetadata, closeExif } from "./exif.js";
export { destRelPath, type Layout } from "./organize.js";
export { Store } from "./store.js";
export { startRcd, rcloneSender, type Rcd } from "./rclone.js";
export { runPipeline, type Sender, type Destination, type PipelineResult } from "./pipeline.js";
