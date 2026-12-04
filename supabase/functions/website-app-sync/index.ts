// Supabase Edge Function: website-app-sync
// Automatic Two-Way API Synchronization Bridge between the separate Website Database/Admin Panel
// and the Arshad Collection Mobile App Supabase Database.
// Security: Verifies HMAC-SHA256 webhook signature (X-Sync-Signature + X-Sync-Timestamp),
// deployment secret, service_role key, or authenticated Admin JWT.

import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers":
    "authorization, x-client-info, apikey, content-type, x-deploy-secret, x-sync-signature, x-sync-timestamp",
};

const MAX_SKEW_SECONDS = 300;

function constantTimeEqual(a: string, b: string): boolean {
  if (!a || !b || a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) {
    diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  }
  return diff === 0;
}

async function computeHmacHex(secret: string, message: string): Promise<string> {
  const key = await crypto.subtle.importKey(
    "raw",
    new TextEncoder().encode(secret),
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign"],
  );
  const sig = await crypto.subtle.sign("HMAC", key, new TextEncoder().encode(message));
  return Array.from(new Uint8Array(sig))
    .map((b) => b.toString(16).padStart(2, "0"))
    .join("");
}

async function sha256Hex(input: string): Promise<string> {
  const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(input));
  return Array.from(new Uint8Array(digest))
    .map((b) => b.toString(16).padStart(2, "0"))
    .join("");
}

async function verifySyncAuth(
  req: Request,
  rawBody: string,
  supabaseAdmin: ReturnType<typeof createClient>,
  serviceRoleKey: string,
): Promise<{ authorized: boolean; statusCode: number; error: string; actor: string }> {
  const syncSecret = (Deno.env.get("WEBSITE_SYNC_SECRET") ?? "").trim();
  const deploySecret = (Deno.env.get("AUTO_MIGRATE_DEPLOY_SECRET") ?? "").trim();
  const anonKey = (Deno.env.get("SUPABASE_ANON_KEY") ?? "").trim();

  // 1. HMAC-SHA256 Signed Webhook from Website API / Worker
  const signatureHeader = (req.headers.get("x-sync-signature") ?? "").trim().replace(/^sha256=/i, "");
  const timestampHeader = (req.headers.get("x-sync-timestamp") ?? "").trim();
  if (syncSecret && signatureHeader && timestampHeader) {
    const tsNum = Number(timestampHeader);
    const nowSec = Math.floor(Date.now() / 1000);
    if (!Number.isFinite(tsNum) || Math.abs(nowSec - tsNum) > MAX_SKEW_SECONDS) {
      return { authorized: false, statusCode: 401, error: "Expired or invalid X-Sync-Timestamp.", actor: "hmac" };
    }
    const expectedSig = await computeHmacHex(syncSecret, `${timestampHeader}.${rawBody}`);
    if (constantTimeEqual(signatureHeader.toLowerCase(), expectedSig.toLowerCase())) {
      return { authorized: true, statusCode: 200, error: "", actor: "website_hmac" };
    }
    return { authorized: false, statusCode: 401, error: "Invalid HMAC signature.", actor: "hmac" };
  }

  // 2. Deploy Secret or Service Role Bearer
  const deployHeader = (req.headers.get("x-deploy-secret") ?? "").trim();
  const token = (req.headers.get("authorization") ?? "").replace(/^Bearer\s+/i, "").trim();
  if (deploySecret && (constantTimeEqual(deployHeader, deploySecret) || constantTimeEqual(token, deploySecret))) {
    return { authorized: true, statusCode: 200, error: "", actor: "deploy_secret" };
  }
  if (serviceRoleKey && constantTimeEqual(token, serviceRoleKey)) {
    return { authorized: true, statusCode: 200, error: "", actor: "service_role" };
  }

  if (!token || (anonKey && constantTimeEqual(token, anonKey)) || token.startsWith("sb_publishable_")) {
    return {
      authorized: false,
      statusCode: 401,
      error: "Unauthorized: signed sync header or admin authentication required.",
      actor: "none",
    };
  }

  // 3. Verified Admin JWT fallback
  try {
    const { data, error } = await supabaseAdmin.auth.getUser(token);
    if (error || !data?.user) {
      return { authorized: false, statusCode: 401, error: "Unauthorized: invalid JWT.", actor: "jwt" };
    }
    const configuredAdmins = (Deno.env.get("ARSHAD_ADMIN_EMAIL") ?? "info@arshadcollection.store,info.arshadcollection@gmail.com")
      .split(",")
      .map((s) => s.trim().toLowerCase())
      .filter(Boolean);
    const email = (data.user.email ?? "").toLowerCase();
    const appRole = String(data.user.app_metadata?.role ?? "").toLowerCase();
    let isAdmin = configuredAdmins.includes(email) || appRole === "admin";
    if (!isAdmin) {
      const { data: roleRow } = await supabaseAdmin
        .from("user_roles")
        .select("role")
        .eq("user_id", data.user.id)
        .maybeSingle();
      isAdmin = String(roleRow?.role ?? "").toLowerCase() === "admin";
    }
    if (!isAdmin) {
      return { authorized: false, statusCode: 403, error: "Forbidden: administrator role required.", actor: email };
    }
    return { authorized: true, statusCode: 200, error: "", actor: email };
  } catch {
    return { authorized: false, statusCode: 401, error: "Token verification failed.", actor: "jwt" };
  }
}

type SyncChange = {
  entity_type: string;
  operation?: "upsert" | "delete";
  website_id?: string;
  app_id?: string;
  updated_at?: string;
  payload: Record<string, unknown>;
};

const ENTITY_TABLE_CONFIG: Record<string, { table: string; conflictCol: string }> = {
  product: { table: "products", conflictCol: "id" },
  products: { table: "products", conflictCol: "id" },
  category: { table: "categories", conflictCol: "id" },
  categories: { table: "categories", conflictCol: "id" },
  banner: { table: "banners", conflictCol: "id" },
  banners: { table: "banners", conflictCol: "id" },
  flash_sale: { table: "flash_sales", conflictCol: "id" },
  flash_sales: { table: "flash_sales", conflictCol: "id" },
  coupon: { table: "coupons", conflictCol: "code" },
  coupons: { table: "coupons", conflictCol: "code" },
  store_settings: { table: "store_settings", conflictCol: "id" },
  courier: { table: "couriers", conflictCol: "code" },
  couriers: { table: "couriers", conflictCol: "code" },
  order: { table: "orders", conflictCol: "order_number" },
  orders: { table: "orders", conflictCol: "order_number" },
  customer_profile: { table: "customer_profiles", conflictCol: "uid" },
  customer_profiles: { table: "customer_profiles", conflictCol: "uid" },
  product_review: { table: "product_reviews", conflictCol: "id" },
  product_reviews: { table: "product_reviews", conflictCol: "id" },
  return_exchange: { table: "return_exchange_requests", conflictCol: "id" },
  return_exchange_requests: { table: "return_exchange_requests", conflictCol: "id" },
};

async function applyInboundWebsiteChanges(
  supabaseAdmin: ReturnType<typeof createClient>,
  changes: SyncChange[],
) {
  await supabaseAdmin.rpc("set_sync_source", { p_source: "website_sync" }).catch(() => null);

  let applied = 0;
  let skipped = 0;
  const errors: string[] = [];

  for (const change of changes) {
    const typeKey = String(change.entity_type ?? "").toLowerCase().trim();
    const cfg = ENTITY_TABLE_CONFIG[typeKey];
    if (!cfg) {
      skipped++;
      errors.push(`Unsupported entity_type '${change.entity_type}'`);
      continue;
    }

    const op = String(change.operation ?? "upsert").toLowerCase();
    const payload = { ...(change.payload ?? {}) };
    const websiteId = String(change.website_id ?? payload[cfg.conflictCol] ?? payload.id ?? "").trim();

    let resolvedAppId = String(change.app_id ?? payload[cfg.conflictCol] ?? "").trim();
    if (!resolvedAppId && websiteId) {
      const { data: mapping } = await supabaseAdmin
        .from("sync_id_mappings")
        .select("app_id")
        .eq("entity_type", cfg.table)
        .eq("website_id", websiteId)
        .maybeSingle();
      if (mapping?.app_id) resolvedAppId = String(mapping.app_id);
    }
    if (!resolvedAppId) resolvedAppId = websiteId;

    if (!resolvedAppId) {
      skipped++;
      errors.push(`Missing identifier for ${cfg.table}`);
      continue;
    }

    if (op === "delete") {
      const { error } = await supabaseAdmin.from(cfg.table).delete().eq(cfg.conflictCol, resolvedAppId);
      if (error) {
        errors.push(`${cfg.table} delete ${resolvedAppId}: ${error.message}`);
      } else {
        applied++;
      }
      continue;
    }

    // Last-Write-Wins conflict check when updated_at is present on both sides
    if (change.updated_at) {
      const incomingMs = Date.parse(String(change.updated_at));
      if (Number.isFinite(incomingMs)) {
        const { data: existingRow } = await supabaseAdmin
          .from(cfg.table)
          .select("updated_at")
          .eq(cfg.conflictCol, resolvedAppId)
          .maybeSingle();
        if (existingRow?.updated_at) {
          const localMs = Date.parse(String(existingRow.updated_at));
          if (Number.isFinite(localMs) && localMs > incomingMs + 1000) {
            skipped++;
            await supabaseAdmin.from("sync_audit_logs").insert({
              direction: "website_to_app",
              entity_type: cfg.table,
              entity_id: resolvedAppId,
              action: "lww_skip",
              status: "skipped",
              details: { local_updated_at: existingRow.updated_at, incoming_updated_at: change.updated_at },
            });
            continue;
          }
        }
      }
    }

    payload[cfg.conflictCol] = resolvedAppId;
    const { error: upsertErr } = await supabaseAdmin
      .from(cfg.table)
      .upsert(payload, { onConflict: cfg.conflictCol });

    if (upsertErr) {
      errors.push(`${cfg.table} upsert ${resolvedAppId}: ${upsertErr.message}`);
      await supabaseAdmin.from("sync_audit_logs").insert({
        direction: "website_to_app",
        entity_type: cfg.table,
        entity_id: resolvedAppId,
        action: "upsert",
        status: "error",
        details: { message: upsertErr.message },
      });
      continue;
    }

    const hash = await sha256Hex(JSON.stringify(payload));
    await supabaseAdmin.from("sync_id_mappings").upsert(
      {
        entity_type: cfg.table,
        app_id: resolvedAppId,
        website_id: websiteId || resolvedAppId,
        last_synced_hash: hash,
      },
      { onConflict: "entity_type,app_id" },
    );

    await supabaseAdmin.from("sync_audit_logs").insert({
      direction: "website_to_app",
      entity_type: cfg.table,
      entity_id: resolvedAppId,
      action: "upsert",
      status: "success",
      details: { website_id: websiteId || resolvedAppId },
    });
    applied++;
  }

  return { applied, skipped, errors };
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") {
    return new Response("ok", { headers: corsHeaders });
  }

  try {
    const supabaseUrl = Deno.env.get("SUPABASE_URL") ?? "";
    const serviceRoleKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "";
    if (!supabaseUrl || !serviceRoleKey) {
      return new Response(
        JSON.stringify({ ok: false, error: "Supabase service credentials missing." }),
        { status: 500, headers: { ...corsHeaders, "Content-Type": "application/json" } },
      );
    }

    const rawBody = req.method === "POST" ? await req.text() : "";
    const supabaseAdmin = createClient(supabaseUrl, serviceRoleKey);

    const auth = await verifySyncAuth(req, rawBody, supabaseAdmin, serviceRoleKey);
    if (!auth.authorized) {
      return new Response(
        JSON.stringify({ ok: false, error: auth.error }),
        { status: auth.statusCode, headers: { ...corsHeaders, "Content-Type": "application/json" } },
      );
    }

    const body = rawBody ? JSON.parse(rawBody) : {};
    const action = String(body.action ?? "sync_health");

    if (action === "inbound_website_changes") {
      const changes = Array.isArray(body.changes) ? (body.changes as SyncChange[]) : [];
      const result = await applyInboundWebsiteChanges(supabaseAdmin, changes);
      await supabaseAdmin.from("sync_watermarks").upsert(
        {
          stream_key: "website_to_app",
          last_cursor: String(body.cursor ?? new Date().toISOString()),
          last_synced_at: new Date().toISOString(),
          records_synced: result.applied,
        },
        { onConflict: "stream_key" },
      );
      return new Response(
        JSON.stringify({ ok: result.errors.length === 0, action, ...result }),
        { status: 200, headers: { ...corsHeaders, "Content-Type": "application/json" } },
      );
    }

    if (action === "pull_app_outbox") {
      const limit = Math.min(200, Math.max(1, Number(body.limit ?? 50)));
      const { data: items, error } = await supabaseAdmin
        .from("sync_outbox")
        .select("*")
        .in("status", ["pending", "retry"])
        .lte("next_retry_at", new Date().toISOString())
        .order("id", { ascending: true })
        .limit(limit);

      if (error) {
        return new Response(
          JSON.stringify({ ok: false, error: error.message }),
          { status: 400, headers: { ...corsHeaders, "Content-Type": "application/json" } },
        );
      }

      return new Response(
        JSON.stringify({ ok: true, action, count: items?.length ?? 0, events: items ?? [] }),
        { status: 200, headers: { ...corsHeaders, "Content-Type": "application/json" } },
      );
    }

    if (action === "ack_outbox") {
      const ids = Array.isArray(body.ids) ? body.ids : [];
      if (ids.length > 0) {
        await supabaseAdmin.from("sync_outbox").update({ status: "completed" }).in("id", ids);
      }
      return new Response(
        JSON.stringify({ ok: true, action, acknowledged: ids.length }),
        { status: 200, headers: { ...corsHeaders, "Content-Type": "application/json" } },
      );
    }

    if (action === "dispatch_outbox") {
      const webhookUrl = (Deno.env.get("WEBSITE_SYNC_WEBHOOK_URL") ?? "").trim();
      const syncSecret = (Deno.env.get("WEBSITE_SYNC_SECRET") ?? "").trim();
      if (!webhookUrl) {
        return new Response(
          JSON.stringify({
            ok: true,
            action,
            dispatched: 0,
            message: "WEBSITE_SYNC_WEBHOOK_URL not set; outbox events queued safely for pull_app_outbox.",
          }),
          { status: 200, headers: { ...corsHeaders, "Content-Type": "application/json" } },
        );
      }

      const { data: pending } = await supabaseAdmin
        .from("sync_outbox")
        .select("*")
        .in("status", ["pending", "retry"])
        .lte("next_retry_at", new Date().toISOString())
        .order("id", { ascending: true })
        .limit(50);

      let dispatched = 0;
      let failed = 0;
      for (const item of pending ?? []) {
        const envelope = JSON.stringify({
          idempotency_key: item.idempotency_key,
          entity_type: item.entity_type,
          entity_id: item.entity_id,
          operation: item.operation,
          payload: item.payload,
          created_at: item.created_at,
        });
        const ts = String(Math.floor(Date.now() / 1000));
        const headers: Record<string, string> = {
          "Content-Type": "application/json",
          "X-Sync-Timestamp": ts,
        };
        if (syncSecret) {
          headers["X-Sync-Signature"] = "sha256=" + (await computeHmacHex(syncSecret, `${ts}.${envelope}`));
        }
        try {
          const resp = await fetch(webhookUrl, { method: "POST", headers, body: envelope });
          if (resp.ok) {
            await supabaseAdmin.from("sync_outbox").update({ status: "completed" }).eq("id", item.id);
            dispatched++;
          } else {
            const nextAttempts = Number(item.attempts ?? 0) + 1;
            const nextStatus = nextAttempts >= 6 ? "dead_letter" : "retry";
            const delaySec = Math.min(3600, Math.pow(2, nextAttempts) * 15);
            await supabaseAdmin
              .from("sync_outbox")
              .update({
                status: nextStatus,
                attempts: nextAttempts,
                last_error: `HTTP ${resp.status}`,
                next_retry_at: new Date(Date.now() + delaySec * 1000).toISOString(),
              })
              .eq("id", item.id);
            failed++;
          }
        } catch (err) {
          const nextAttempts = Number(item.attempts ?? 0) + 1;
          await supabaseAdmin
            .from("sync_outbox")
            .update({
              status: nextAttempts >= 6 ? "dead_letter" : "retry",
              attempts: nextAttempts,
              last_error: err instanceof Error ? err.message : String(err),
              next_retry_at: new Date(Date.now() + 60_000).toISOString(),
            })
            .eq("id", item.id);
          failed++;
        }
      }
      return new Response(
        JSON.stringify({ ok: failed === 0, action, dispatched, failed }),
        { status: 200, headers: { ...corsHeaders, "Content-Type": "application/json" } },
      );
    }

    if (action === "pull_from_website") {
      const pullUrl = (Deno.env.get("WEBSITE_SYNC_PULL_URL") ?? "").trim();
      const syncSecret = (Deno.env.get("WEBSITE_SYNC_SECRET") ?? "").trim();
      if (!pullUrl) {
        return new Response(
          JSON.stringify({
            ok: true,
            action,
            applied: 0,
            message: "WEBSITE_SYNC_PULL_URL not configured yet; inbound_website_changes webhook ready.",
          }),
          { status: 200, headers: { ...corsHeaders, "Content-Type": "application/json" } },
        );
      }

      const { data: watermark } = await supabaseAdmin
        .from("sync_watermarks")
        .select("last_cursor")
        .eq("stream_key", "website_to_app")
        .maybeSingle();

      const cursor = encodeURIComponent(String(watermark?.last_cursor ?? ""));
      const targetUrl = pullUrl.includes("?") ? `${pullUrl}&cursor=${cursor}` : `${pullUrl}?cursor=${cursor}`;
      const ts = String(Math.floor(Date.now() / 1000));
      const headers: Record<string, string> = { "X-Sync-Timestamp": ts };
      if (syncSecret) {
        headers["X-Sync-Signature"] = "sha256=" + (await computeHmacHex(syncSecret, `${ts}.`));
      }
      const resp = await fetch(targetUrl, { headers });
      if (!resp.ok) {
        return new Response(
          JSON.stringify({ ok: false, action, error: `Website pull failed with HTTP ${resp.status}` }),
          { status: 502, headers: { ...corsHeaders, "Content-Type": "application/json" } },
        );
      }
      const remoteData = await resp.json();
      const changes = Array.isArray(remoteData?.changes) ? (remoteData.changes as SyncChange[]) : [];
      const result = await applyInboundWebsiteChanges(supabaseAdmin, changes);
      await supabaseAdmin.from("sync_watermarks").upsert(
        {
          stream_key: "website_to_app",
          last_cursor: String(remoteData?.next_cursor ?? new Date().toISOString()),
          last_synced_at: new Date().toISOString(),
          records_synced: result.applied,
        },
        { onConflict: "stream_key" },
      );
      return new Response(
        JSON.stringify({ ok: true, action, ...result }),
        { status: 200, headers: { ...corsHeaders, "Content-Type": "application/json" } },
      );
    }

    // Default: sync_health
    const { count: pendingOutbox } = await supabaseAdmin
      .from("sync_outbox")
      .select("*", { count: "exact", head: true })
      .in("status", ["pending", "retry"]);
    const { data: watermarks } = await supabaseAdmin.from("sync_watermarks").select("*");
    return new Response(
      JSON.stringify({
        ok: true,
        action: "sync_health",
        actor: auth.actor,
        pending_outbox: pendingOutbox ?? 0,
        watermarks: watermarks ?? [],
        webhook_configured: Boolean((Deno.env.get("WEBSITE_SYNC_WEBHOOK_URL") ?? "").trim()),
        pull_configured: Boolean((Deno.env.get("WEBSITE_SYNC_PULL_URL") ?? "").trim()),
        hmac_configured: Boolean((Deno.env.get("WEBSITE_SYNC_SECRET") ?? "").trim()),
      }),
      { status: 200, headers: { ...corsHeaders, "Content-Type": "application/json" } },
    );
  } catch (err) {
    return new Response(
      JSON.stringify({ ok: false, error: err instanceof Error ? err.message : String(err) }),
      { status: 500, headers: { ...corsHeaders, "Content-Type": "application/json" } },
    );
  }
});
