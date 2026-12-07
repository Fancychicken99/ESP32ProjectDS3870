import { Auth0Client } from "@auth0/auth0-spa-js";

const callback = window.location.origin + window.location.pathname;
const domain = import.meta.env.VITE_AUTH0_DOMAIN;
const clientId = import.meta.env.VITE_AUTH0_CLIENT_ID;
const audience = import.meta.env.VITE_AUTH0_AUDIENCE;
const client = domain && clientId && audience ? new Auth0Client({
  domain, clientId, authorizationParams: { audience, redirect_uri: callback },
}) : undefined;

export const signInAvailable = Boolean(client);
export const signIn = (signup = false) => client?.loginWithRedirect({
  appState: { route: window.location.hash || "#account" },
  authorizationParams: signup ? { screen_hint: "signup" } : {},
});
export const signOut = () => client?.logout({ logoutParams: { returnTo: callback } });

export async function loadAccount() {
  if (!client) return undefined;
  const params = new URLSearchParams(window.location.search);
  if (params.has("state") && (params.has("code") || params.has("error"))) {
    try {
      const { appState } = await client.handleRedirectCallback<{ route?: string }>();
      window.history.replaceState(null, "", callback + (appState?.route?.startsWith("#") ? appState.route : "#account"));
    } catch (error) {
      window.history.replaceState(null, "", callback + "#account");
      throw error;
    }
  } else {
    await client.checkSession();
  }
  return client.getUser();
}

export async function readingApi<T>(path: string, options: RequestInit = {}): Promise<T> {
  if (!client) throw new Error("Sign-in is unavailable.");
  const token = await client.getTokenSilently();
  const headers = new Headers(options.headers);
  headers.set("Authorization", `Bearer ${token}`);
  if (options.body) headers.set("Content-Type", "application/json");
  const response = await fetch(`/api/v1/${path}`, { ...options, headers, redirect: "error" });
  const data = await response.json();
  if (!response.ok) throw new Error(data.error || "Reading service unavailable.");
  return data as T;
}
