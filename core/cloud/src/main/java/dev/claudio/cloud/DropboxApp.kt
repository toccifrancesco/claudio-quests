package dev.claudio.cloud

/**
 * The suite's app on Dropbox: "App folder" access, so it only ever sees its own folder. The key says which app is asking and is
 * no secret; the app's secret is not used, and must never be put here. A fork of the suite registers its own and changes this line.
 */
const val DROPBOX_APP_KEY = "your-dropbox-app-key"
