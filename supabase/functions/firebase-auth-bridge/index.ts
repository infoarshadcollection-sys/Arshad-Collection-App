// Supabase Edge Function: firebase-auth-bridge
// Independently validates the caller's Supabase Auth JWT via supabaseAdmin.auth.getUser(token)
// and mints a short-lived RS256 Firebase Custom Auth Token for Arshad Collection Android Firestore access.
// Security: FIREBASE_SERVICE_ACCOUNT_JSON and SUPABASE_SERVICE_ROLE_KEY stay strictly server-side (Deno.env).
// Deploy: supabase functions deploy firebase-auth-bridge --no-verify-jwt

import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
};

const ADMIN_EMAIL_ALLOWLIST = new Set([
  "info@arshadcollection.store",
  "info.arshadcollection@gmail.com",
]);

interface ServiceAccount {
  client_email: string;
  private_key: string;
  project_id?: string;
}

function jsonResponse(body: Record<string, unknown>, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { ...corsHeaders, "Content-Type": "application/json" },
  });
}

function base64UrlEncodeBytes(bytes: Uint8Array): string {
  let binary = "";
  for (let i = 0; i < bytes.length; i++) {
    binary += String.fromCharCode(bytes[i]);
  }
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/g, "");
}

function base64UrlEncodeJson(obj: unknown): string {
  const bytes = new TextEncoder().encode(JSON.stringify(obj));
  return base64UrlEncodeBytes(bytes);
}

function pemToArrayBuffer(pem: string): ArrayBuffer {
  const clean = pem
    .replace(/\\n/g, "\n")
    .replace(/-----BEGIN PRIVATE KEY-----/g, "")
    .replace(/-----END PRIVATE KEY-----/g, "")
    .replace(/\s+/g, "");
  const raw = atob(clean);
  const out = new Uint8Array(raw.length);
  for (let i = 0; i < raw.length; i++) {
    out[i] = raw.charCodeAt(i);
  }
  return out.buffer;
}

async function createFirebaseCustomToken(
  serviceAccount: ServiceAccount,
  uid: string,
  claims: Record<string, unknown>
): Promise<{ token: string; expiresAtMs: number }> {
  const nowSec = Math.floor(Date.now() / 1000);
  const expSec = nowSec + 3600;
  const header = { alg: "RS256", typ: "JWT" };
  const payload = {
    iss: serviceAccount.client_email,
    sub: serviceAccount.client_email,
    aud: "https://identitytoolkit.googleapis.com/google.identity.identitytoolkit.v1.IdentityToolkit",
    iat: nowSec,
    exp: expSec,
    uid,
    claims,
  };

  const signingInput = `${base64UrlEncodeJson(header)}.${base64UrlEncodeJson(payload)}`;
  const keyData = pemToArrayBuffer(serviceAccount.private_key);
  const cryptoKey = await crypto.subtle.importKey(
    "pkcs8",
    keyData,
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["sign"]
  );
  const signature = await crypto.subtle.sign(
    "RSASSA-PKCS1-v1_5",
    cryptoKey,
    new TextEncoder().encode(signingInput)
  );
  const encodedSig = base64UrlEncodeBytes(new Uint8Array(signature));
  return {
    token: `${signingInput}.${encodedSig}`,
    expiresAtMs: expSec * 1000,
  };
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") {
    return new Response("ok", { headers: corsHeaders });
  }

  if (req.method !== "POST") {
    return jsonResponse({ error: "Method not allowed" }, 405);
  }

  try {
    const supabaseUrl = Deno.env.get("SUPABASE_URL") ?? "";
    const serviceRoleKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "";
    const rawServiceAccount = Deno.env.get("FIREBASE_SERVICE_ACCOUNT_JSON") ?? "";

    if (!supabaseUrl || !serviceRoleKey) {
      return jsonResponse({ error: "Supabase server environment is not configured." }, 500);
    }

    if (!rawServiceAccount) {
      return jsonResponse(
        {
          error: "FIREBASE_SERVICE_ACCOUNT_JSON secret is not configured in Supabase Edge Function Secrets.",
          code: "FIREBASE_BRIDGE_NOT_CONFIGURED",
        },
        503
      );
    }

    const authHeader = req.headers.get("authorization") ?? "";
    const token = authHeader.replace(/^Bearer\s+/i, "").trim();
    if (!token) {
      return jsonResponse({ error: "Unauthorized: Bearer Supabase session token is required." }, 401);
    }

    const supabaseAdmin = createClient(supabaseUrl, serviceRoleKey, {
      auth: { autoRefreshToken: false, persistSession: false },
    });

    const { data, error } = await supabaseAdmin.auth.getUser(token);
    if (error || !data?.user) {
      return jsonResponse({ error: "Unauthorized: Invalid or expired Supabase session token." }, 401);
    }

    const user = data.user;
    const email = (user.email ?? "").trim().toLowerCase();
    const appRole = String(user.app_metadata?.role ?? "").trim().toLowerCase();
    const userRole = String(user.user_metadata?.role ?? "").trim().toLowerCase();

    const isAdmin =
      appRole === "admin" ||
      userRole === "admin" ||
      (email.length > 0 && ADMIN_EMAIL_ALLOWLIST.has(email));

    const serviceAccount = JSON.parse(rawServiceAccount) as ServiceAccount;
    if (!serviceAccount.client_email || !serviceAccount.private_key) {
      return jsonResponse({ error: "Malformed FIREBASE_SERVICE_ACCOUNT_JSON secret." }, 500);
    }

    const customClaims: Record<string, unknown> = {
      isAdmin,
      role: isAdmin ? "admin" : "customer",
      email,
    };

    const { token: customToken, expiresAtMs } = await createFirebaseCustomToken(
      serviceAccount,
      user.id,
      customClaims
    );

    return jsonResponse({
      customToken,
      uid: user.id,
      email,
      isAdmin,
      role: isAdmin ? "admin" : "customer",
      expiresAtMs,
      firebaseProjectId: serviceAccount.project_id ?? "",
    });
  } catch (err) {
    console.error("firebase-auth-bridge error:", err);
    return jsonResponse({ error: "Internal server error minting Firebase access token." }, 500);
  }
});
