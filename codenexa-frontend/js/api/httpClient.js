import { CONFIG } from "../config.js";
import { getToken, clearSession } from "../core/session.js";

export class ApiError extends Error {
  constructor(status, message, fieldErrors = {}) {
    super(message);
    this.status = status;
    this.fieldErrors = fieldErrors;
  }
}

// The only place that calls fetch(): adds the token and handles errors the same way everywhere.
export async function request(path, { method = "GET", body, auth = true } = {}) {
  const headers = {};
  if (body !== undefined) headers["Content-Type"] = "application/json";
  if (auth) {
    const token = getToken();
    if (token) headers["Authorization"] = `Bearer ${token}`;
  }

  let response;
  try {
    response = await fetch(CONFIG.API_BASE_URL + path, {
      method,
      headers,
      body: body !== undefined ? JSON.stringify(body) : undefined,
    });
  } catch {
    throw new ApiError(0, "Cannot reach the server. Make sure the backend is running.");
  }

  // Token missing, expired or rejected on a protected call: end the session.
  if (response.status === 401 && auth) {
    clearSession();
    window.location.replace(`${CONFIG.ROUTES.LOGIN}?expired=1`);
    throw new ApiError(401, "Session expired.");
  }

  const data = response.status === 204 ? null : await response.json().catch(() => null);
  if (!response.ok) {
    throw new ApiError(response.status, data?.message || "Something went wrong.", data?.fieldErrors || {});
  }
  return data;
}


// Uploads a FormData (files) and reports progress. The browser sets the multipart Content-Type itself.
export function upload(path, formData, { method = "POST", onProgress } = {}) {
  return new Promise((resolve, reject) => {
    const xhr = new XMLHttpRequest();
    xhr.open(method, CONFIG.API_BASE_URL + path);
    xhr.responseType = "json";

    const token = getToken();
    if (token) xhr.setRequestHeader("Authorization", `Bearer ${token}`);

    if (onProgress) {
      xhr.upload.addEventListener("progress", (event) => {
        if (event.lengthComputable) onProgress(Math.round((event.loaded / event.total) * 100));
      });
    }

    xhr.onload = () => {
      const data = xhr.response;
      if (xhr.status === 401) {
        clearSession();
        window.location.replace(`${CONFIG.ROUTES.LOGIN}?expired=1`);
        reject(new ApiError(401, "Session expired."));
      } else if (xhr.status >= 200 && xhr.status < 300) {
        resolve(data);
      } else {
        reject(new ApiError(xhr.status, data?.message || "Upload failed.", data?.fieldErrors || {}));
      }
    };
    xhr.onerror = () =>
      reject(new ApiError(0, "Upload failed. Check your connection, the file sizes and that the backend is running."));

    xhr.send(formData);
  });
}