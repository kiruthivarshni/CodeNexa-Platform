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