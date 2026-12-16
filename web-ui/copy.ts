import { cpSync, existsSync, mkdirSync, rmSync } from "node:fs";

// Copies the built single-page app into the Android web module's resources.
const BUILD_OUTPUT = "./build/client";
const ANDROID_STATIC_DIR = "../web/src/main/resources/static";

if (!existsSync(BUILD_OUTPUT)) {
  console.error("Source directory not found: " + BUILD_OUTPUT);
  console.error("Run the web-ui build first.");
  process.exit(1);
}

try {
  rmSync(ANDROID_STATIC_DIR, { recursive: true, force: true });
  mkdirSync(ANDROID_STATIC_DIR, { recursive: true });
  cpSync(BUILD_OUTPUT, ANDROID_STATIC_DIR, { recursive: true });
  console.log("Copied " + BUILD_OUTPUT + " to " + ANDROID_STATIC_DIR);
} catch (error) {
  console.error("Copy failed:", error);
  process.exit(1);
}
