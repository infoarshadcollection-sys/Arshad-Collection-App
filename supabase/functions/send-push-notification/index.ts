// Supabase Edge Function: send-push-notification
// Deploy with:
//   supabase functions deploy send-push-notification
// Set secret in Supabase Dashboard -> Edge Functions -> Secrets:
//   FIREBASE_SERVICE_ACCOUNT_JSON = <entire Firebase service account JSON string>

import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type, x-arshad-admin-email, x-deploy-secret",
};

interface PushRequestPayload {
  notification_id?: string;
  dedup_key?: string;
  title: string;
  message: string;
  type?: string;
  image_url?: string;
  action_link?: string;
  product_id?: number;
  product_supabase_id?: string;
  order_number?: string;
  topic?: string;
  target_audience?: string;
  sender_device_id?: string;
}

function base64UrlEncode(input: Uint8Array | string): string {
  const bytes = typeof input === "string" ? new TextEncoder().encode(input) : input;
  let binary = "";
  for (const b of bytes) binary += String.fromCharCode(b);
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

function pemToArrayBuffer(pem: string): ArrayBuffer {
  const b64 = pem
    .replace("-----BEGIN PRIVATE KEY-----", "")
    .replace("-----END PRIVATE KEY-----", "")
    .replace(/\s+/g, "");
  const raw = atob(b64);
  const buf = new Uint8Array(raw.length);
  for (let i = 0; i < raw.length; i++) buf[i] = raw.charCodeAt(i);
  return buf.buffer;
}

async function getFirebaseAccessToken(serviceAccount: {
  client_email: string;
  private_key: string;
  token_uri?: string;
}): Promise<string> {
  const now = Math.floor(Date.now() / 1000);
  const header = base64UrlEncode(JSON.stringify({ alg: "RS256", typ: "JWT" }));
  const claim = base64UrlEncode(
    JSON.stringify({
      iss: serviceAccount.client_email,
      scope: "https://www.googleapis.com/auth/firebase.messaging",
      aud: serviceAccount.token_uri || "https://oauth2.googleapis.com/token",
      iat: now,
      exp: now + 3600,
    }),
  );

  const unsignedJwt = `${header}.${claim}`;
  const key = await crypto.subtle.importKey(
    "pkcs8",
    pemToArrayBuffer(serviceAccount.private_key),
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["sign"],
  );
  const sigBuf = await crypto.subtle.sign(
    "RSASSA-PKCS1-v1_5",
    key,
    new TextEncoder().encode(unsignedJwt),
  );
  const jwt = `${unsignedJwt}.${base64UrlEncode(new Uint8Array(sigBuf))}`;

  const tokenResp = await fetch(serviceAccount.token_uri || "https://oauth2.googleapis.com/token", {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion: jwt,
    }),
  });
  const tokenJson = await tokenResp.json();
  if (!tokenResp.ok || !tokenJson.access_token) {
    throw new Error(`Google OAuth token error: ${JSON.stringify(tokenJson)}`);
  }
  return tokenJson.access_token;
}

function resolveChannelId(type: string): string {
  switch (type.toUpperCase()) {
    case "NEW_PRODUCT":
      return "arshad_new_products";
    case "PRODUCT_UPDATE":
      return "arshad_product_updates";
    case "ORDER":
      return "arshad_orders";
    default:
      return "arshad_announcements";
  }
}

function resolveNavTarget(payload: PushRequestPayload): string {
  const type = (payload.type || "ANNOUNCEMENT").toUpperCase();
  if ((payload.product_id && payload.product_id > 0) || payload.product_supabase_id || type === "NEW_PRODUCT" || type === "PRODUCT_UPDATE") {
    return "product_detail";
  }
  if (payload.order_number || type === "ORDER") {
    return "order_detail";
  }
  if (payload.action_link) {
    return "announcement_link";
  }
  return "notifications";
}

function constantTimeEqual(a: string, b: string): boolean {
  if (!a || !b || a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) {
    diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  }
  return diff === 0;
}

async function authorizePushDispatch(
  req: Request,
  supabaseAdmin: ReturnType<typeof createClient>,
  serviceRoleKey: string,
): Promise<{ authorized: boolean; statusCode: 200 | 401 | 403; error: string }> {
  const deploySecret = (Deno.env.get("AUTO_MIGRATE_DEPLOY_SECRET") ?? "").trim();
  const anonKey = (Deno.env.get("SUPABASE_ANON_KEY") ?? "").trim();
  const deployHeader = (req.headers.get("x-deploy-secret") ?? "").trim();
  const authHeader = req.headers.get("authorization") ?? "";
  const token = authHeader.replace(/^Bearer\s+/i, "").trim();

  if (deploySecret && (constantTimeEqual(deployHeader, deploySecret) || constantTimeEqual(token, deploySecret))) {
    return { authorized: true, statusCode: 200, error: "" };
  }
  if (serviceRoleKey && constantTimeEqual(token, serviceRoleKey)) {
    return { authorized: true, statusCode: 200, error: "" };
  }
  if (!token || (anonKey && constantTimeEqual(token, anonKey)) || token.startsWith("sb_publishable_")) {
    return {
      authorized: false,
      statusCode: 401,
      error: "Unauthorized: valid admin session or deployment secret required.",
    };
  }

  const configuredAdmins = (Deno.env.get("ARSHAD_ADMIN_EMAIL") ?? "info@arshadcollection.store,info.arshadcollection@gmail.com")
    .split(",")
    .map((e) => e.trim().toLowerCase())
    .filter(Boolean);

  try {
    const { data, error } = await supabaseAdmin.auth.getUser(token);
    if (error || !data?.user) {
      return { authorized: false, statusCode: 401, error: "Unauthorized: invalid or expired admin session." };
    }
    const email = (data.user.email ?? "").toLowerCase();
    const appRole = String(data.user.app_metadata?.role ?? "").toLowerCase();
    let dbRoleAdmin = false;
    if (!configuredAdmins.includes(email) && appRole !== "admin") {
      const { data: roleRow } = await supabaseAdmin
        .from("user_roles")
        .select("role")
        .eq("user_id", data.user.id)
        .maybeSingle();
      dbRoleAdmin = String(roleRow?.role ?? "").toLowerCase() === "admin";
    }
    if (!configuredAdmins.includes(email) && appRole !== "admin" && !dbRoleAdmin) {
      return { authorized: false, statusCode: 403, error: "Forbidden: administrator privileges required." };
    }
    return { authorized: true, statusCode: 200, error: "" };
  } catch {
    return { authorized: false, statusCode: 401, error: "Unauthorized: token verification failed." };
  }
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") {
    return new Response("ok", { headers: corsHeaders });
  }

  try {
    const supabaseUrl = Deno.env.get("SUPABASE_URL") ?? "";
    const serviceRoleKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "";
    const serviceAccountRaw = Deno.env.get("FIREBASE_SERVICE_ACCOUNT_JSON") ?? "";

    if (!supabaseUrl || !serviceRoleKey) {
      return new Response(JSON.stringify({ error: "Missing Supabase service credentials" }), {
        status: 500,
        headers: { ...corsHeaders, "Content-Type": "application/json" },
      });
    }

    const supabase = createClient(supabaseUrl, serviceRoleKey);

    // Security check (verify_jwt = false): never allow public unauthenticated FCM push broadcasts
    const authCheck = await authorizePushDispatch(req, supabase, serviceRoleKey);
    if (!authCheck.authorized) {
      return new Response(JSON.stringify({ error: authCheck.error }), {
        status: authCheck.statusCode,
        headers: { ...corsHeaders, "Content-Type": "application/json" },
      });
    }

    if (!serviceAccountRaw) {
      return new Response(JSON.stringify({ error: "Missing FIREBASE_SERVICE_ACCOUNT_JSON secret" }), {
        status: 500,
        headers: { ...corsHeaders, "Content-Type": "application/json" },
      });
    }

    const payload: PushRequestPayload = await req.json();
    const title = (payload.title || "").trim();
    const message = (payload.message || "").trim();
    if (!title || !message) {
      return new Response(JSON.stringify({ error: "Both title and message are required" }), {
        status: 400,
        headers: { ...corsHeaders, "Content-Type": "application/json" },
      });
    }

    const notificationId = payload.notification_id || crypto.randomUUID();
    const dedupKey = payload.dedup_key || `notif_${notificationId}`;
    const type = (payload.type || "ANNOUNCEMENT").toUpperCase();
    const channelId = resolveChannelId(type);
    const navTarget = resolveNavTarget(payload);

    // Fetch all registered push-enabled devices (both logged-in customers and guest users), excluding sender device
    let query = supabase
      .from("device_tokens")
      .select("device_id, fcm_token")
      .eq("notifications_enabled", true)
      .neq("fcm_token", "");

    if (payload.target_audience === "logged_in") {
      query = query.eq("is_guest", false);
    } else if (payload.target_audience === "guests") {
      query = query.eq("is_guest", true);
    }

    const { data: devices, error: dbErr } = await query;
    if (dbErr) {
      throw new Error(`Failed querying device_tokens: ${dbErr.message}`);
    }

    const activeTokens = (devices || [])
      .filter((d) => d.fcm_token && d.device_id !== (payload.sender_device_id || ""))
      .map((d) => ({ deviceId: d.device_id, token: d.fcm_token }));

    const serviceAccount = JSON.parse(serviceAccountRaw);
    const accessToken = await getFirebaseAccessToken(serviceAccount);
    const fcmEndpoint = `https://fcm.googleapis.com/v1/projects/${serviceAccount.project_id}/messages:send`;

    const dataMap: Record<string, string> = {
      notification_id: notificationId,
      dedup_key: dedupKey,
      type,
      title,
      body: message,
      message,
      action_link: payload.action_link || "",
      image_url: payload.image_url || "",
      product_id: String(payload.product_id || 0),
      product_supabase_id: payload.product_supabase_id || "",
      order_number: payload.order_number || "",
      sender_device_id: payload.sender_device_id || "",
      navigate_to: navTarget,
    };

    const androidConfig = {
      priority: "HIGH",
      notification: {
        title,
        body: message,
        icon: "ic_notification_arrival",
        color: "#D4AF37",
        channel_id: channelId,
        tag: dedupKey,
      },
    };

    let sentCount = 0;
    const staleDeviceIds: string[] = [];

    if (activeTokens.length > 0) {
      await Promise.all(
        activeTokens.map(async ({ deviceId, token }) => {
          const resp = await fetch(fcmEndpoint, {
            method: "POST",
            headers: {
              Authorization: `Bearer ${accessToken}`,
              "Content-Type": "application/json",
            },
            body: JSON.stringify({
              message: {
                token,
                notification: {
                  title,
                  body: message,
                  ...(payload.image_url ? { image: payload.image_url } : {}),
                },
                data: dataMap,
                android: androidConfig,
              },
            }),
          });
          if (resp.ok) {
            sentCount++;
          } else {
            const errTxt = await resp.text();
            if (errTxt.includes("UNREGISTERED") || errTxt.includes("NOT_FOUND")) {
              staleDeviceIds.push(deviceId);
            }
          }
        }),
      );
    } else {
      // Fallback to topic broadcast if device table has no individual tokens yet
      const topic = payload.topic || "all_customers";
      const resp = await fetch(fcmEndpoint, {
        method: "POST",
        headers: {
          Authorization: `Bearer ${accessToken}`,
          "Content-Type": "application/json",
        },
        body: JSON.stringify({
          message: {
            topic,
            notification: {
              title,
              body: message,
              ...(payload.image_url ? { image: payload.image_url } : {}),
            },
            data: dataMap,
            android: androidConfig,
          },
        }),
      });
      if (resp.ok) sentCount = 1;
    }

    // Clean up stale unregistered tokens automatically
    if (staleDeviceIds.length > 0) {
      await supabase
        .from("device_tokens")
        .update({ fcm_token: "", notifications_enabled: false })
        .in("device_id", staleDeviceIds);
    }

    await supabase
      .from("notifications")
      .update({ delivery_status: sentCount > 0 ? "DELIVERED" : "SENT" })
      .eq("id", notificationId);

    return new Response(
      JSON.stringify({
        ok: true,
        notification_id: notificationId,
        dedup_key: dedupKey,
        sent_count: sentCount,
        cleaned_stale_tokens: staleDeviceIds.length,
      }),
      { status: 200, headers: { ...corsHeaders, "Content-Type": "application/json" } },
    );
  } catch (err) {
    return new Response(
      JSON.stringify({ error: err instanceof Error ? err.message : String(err) }),
      { status: 500, headers: { ...corsHeaders, "Content-Type": "application/json" } },
    );
  }
});
