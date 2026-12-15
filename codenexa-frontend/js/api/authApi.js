import { request } from "./httpClient.js";

export const register = (payload) => request("/auth/register", { method: "POST", body: payload, auth: false });

export const login = (payload) => request("/auth/login", { method: "POST", body: payload, auth: false });

export const getCurrentUser = () => request("/users/me");