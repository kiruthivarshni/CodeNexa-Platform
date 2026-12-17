// Single place for settings used across the frontend.
export const CONFIG = {
  API_BASE_URL: "http://localhost:8080/api",
  BRAND: {
    NAME: "CodeNexa",
    LOGO_PATH: "../assets/images/logo-placeholder.svg", // change this when your logo is ready
  },
  // All pages live in the same folder (pages/), so these are simple file names.
  ROUTES: {
    LOGIN: "login.html",
    REGISTER: "register.html",
    DASHBOARD: "project-hub.html", // where users land after login: the Project Hub
  },
  // Must match codenexa.upload.* in the backend. The server enforces them; these give early feedback.
  UPLOAD: {
    MAX_FILE_BYTES: 2 * 1024 * 1024,
    MAX_UPLOAD_BYTES: 50 * 1024 * 1024,
    MAX_FILES: 2000,
    ALLOWED_EXTENSIONS: ["java", "kt", "xml", "properties", "yml", "yaml", "json", "sql", "md", "txt", "gradle", "html", "css", "js", "ts", "py"],
    IGNORED_FOLDERS: [".git", "target", "node_modules", ".idea", ".vscode", "__macosx"],
  },
};