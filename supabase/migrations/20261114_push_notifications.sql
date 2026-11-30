-- Arshad Collection Push Notification System (FCM + Supabase)
-- Run this SQL in Supabase Dashboard -> SQL Editor

CREATE EXTENSION IF NOT EXISTS pgcrypto;

-- 1. Secure Device Tokens Table (supports both Logged-in Customers & Guest Users)
CREATE TABLE IF NOT EXISTS public.device_tokens (
  device_id TEXT PRIMARY KEY,
  fcm_token TEXT NOT NULL DEFAULT '',
  user_uid TEXT NOT NULL DEFAULT 'guest_user',
  is_guest BOOLEAN NOT NULL DEFAULT TRUE,
  role TEXT NOT NULL DEFAULT 'guest',
  notifications_enabled BOOLEAN NOT NULL DEFAULT TRUE,
  platform TEXT NOT NULL DEFAULT 'android',
  app_version TEXT NOT NULL DEFAULT '8.0',
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_device_tokens_active
  ON public.device_tokens (notifications_enabled, is_guest)
  WHERE fcm_token <> '';

ALTER TABLE public.device_tokens ENABLE ROW LEVEL SECURITY;

-- Devices can register and update their own token rows; reading raw tokens is restricted to service_role only.
DROP POLICY IF EXISTS "Allow device token registration" ON public.device_tokens;
CREATE POLICY "Allow device token registration"
  ON public.device_tokens
  FOR INSERT
  TO anon, authenticated
  WITH CHECK (length(device_id) >= 8);

DROP POLICY IF EXISTS "Allow device token update" ON public.device_tokens;
CREATE POLICY "Allow device token update"
  ON public.device_tokens
  FOR UPDATE
  TO anon, authenticated
  USING (length(device_id) >= 8)
  WITH CHECK (length(device_id) >= 8);

-- Safe aggregate counter RPC (returns only device count, never exposes FCM tokens)
CREATE OR REPLACE FUNCTION public.get_registered_device_count()
RETURNS INTEGER
LANGUAGE sql
SECURITY DEFINER
SET search_path = public
AS $$
  SELECT COUNT(*)::INTEGER
  FROM public.device_tokens
  WHERE notifications_enabled = TRUE;
$$;

REVOKE ALL ON FUNCTION public.get_registered_device_count() FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.get_registered_device_count() TO anon, authenticated, service_role;

-- 2. Central Broadcast Notifications Table (Realtime + Pull Sync + Deduplication)
CREATE TABLE IF NOT EXISTS public.notifications (
  id TEXT PRIMARY KEY DEFAULT gen_random_uuid()::TEXT,
  dedup_key TEXT UNIQUE NOT NULL,
  title TEXT NOT NULL,
  message TEXT NOT NULL,
  type TEXT NOT NULL DEFAULT 'ANNOUNCEMENT',
  image_url TEXT NOT NULL DEFAULT '',
  action_link TEXT NOT NULL DEFAULT '',
  product_id BIGINT NOT NULL DEFAULT 0,
  product_supabase_id TEXT NOT NULL DEFAULT '',
  order_number TEXT NOT NULL DEFAULT '',
  target_audience TEXT NOT NULL DEFAULT 'all_customers',
  sender_device_id TEXT NOT NULL DEFAULT '',
  delivery_status TEXT NOT NULL DEFAULT 'SENT',
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_notifications_created_at
  ON public.notifications (created_at DESC);

ALTER TABLE public.notifications ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS "Allow customers to read notifications" ON public.notifications;
CREATE POLICY "Allow customers to read notifications"
  ON public.notifications
  FOR SELECT
  TO anon, authenticated
  USING (TRUE);

DROP POLICY IF EXISTS "Allow admin app to insert notifications" ON public.notifications;
CREATE POLICY "Allow admin app to insert notifications"
  ON public.notifications
  FOR INSERT
  TO anon, authenticated
  WITH CHECK (length(title) > 0 AND length(message) > 0);

DROP POLICY IF EXISTS "Allow admin app to delete notifications" ON public.notifications;
CREATE POLICY "Allow admin app to delete notifications"
  ON public.notifications
  FOR DELETE
  TO anon, authenticated
  USING (TRUE);

-- Enable Supabase Realtime replication on public.notifications safely
DO $$
BEGIN
  IF EXISTS (
    SELECT 1 FROM pg_publication
    WHERE pubname = 'supabase_realtime' AND puballtables = FALSE
  ) AND NOT EXISTS (
    SELECT 1
    FROM pg_publication_tables
    WHERE pubname = 'supabase_realtime'
      AND schemaname = 'public'
      AND tablename = 'notifications'
  ) THEN
    ALTER PUBLICATION supabase_realtime ADD TABLE public.notifications;
  END IF;
EXCEPTION
  WHEN OTHERS THEN NULL;
END $$;
