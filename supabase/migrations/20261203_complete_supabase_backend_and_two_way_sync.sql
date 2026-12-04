-- Arshad Collection Complete Supabase Backend, RLS, Storage, Spin & Win, and Two-Way Website Sync Migration
-- Safe & idempotent: preserves existing Website policies and uses safe order_items schema.

CREATE EXTENSION IF NOT EXISTS pgcrypto;

-- 1. Core Catalog, Marketing & Store Settings
CREATE TABLE IF NOT EXISTS public.products (
  id TEXT PRIMARY KEY DEFAULT gen_random_uuid()::TEXT,
  name TEXT NOT NULL,
  slug TEXT NOT NULL DEFAULT '',
  description TEXT NOT NULL DEFAULT '',
  short_description TEXT NOT NULL DEFAULT '',
  category_id TEXT NOT NULL DEFAULT 'men',
  subcategory_id TEXT NOT NULL DEFAULT '',
  brand TEXT NOT NULL DEFAULT 'Arshad Collection',
  sku TEXT NOT NULL DEFAULT '',
  images JSONB NOT NULL DEFAULT '[]'::jsonb,
  price DOUBLE PRECISION NOT NULL DEFAULT 0,
  sale_price DOUBLE PRECISION,
  discount_price DOUBLE PRECISION,
  cost_price DOUBLE PRECISION,
  stock INTEGER NOT NULL DEFAULT 0,
  low_stock_threshold INTEGER NOT NULL DEFAULT 3,
  sizes JSONB NOT NULL DEFAULT '[]'::jsonb,
  colors JSONB NOT NULL DEFAULT '[]'::jsonb,
  tags JSONB NOT NULL DEFAULT '[]'::jsonb,
  rating DOUBLE PRECISION NOT NULL DEFAULT 4.8,
  review_count INTEGER NOT NULL DEFAULT 0,
  is_featured BOOLEAN NOT NULL DEFAULT FALSE,
  is_best_seller BOOLEAN NOT NULL DEFAULT FALSE,
  is_new_arrival BOOLEAN NOT NULL DEFAULT FALSE,
  is_active BOOLEAN NOT NULL DEFAULT TRUE,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS public.categories (
  id TEXT PRIMARY KEY,
  name TEXT NOT NULL,
  slug TEXT NOT NULL DEFAULT '',
  tagline TEXT NOT NULL DEFAULT '',
  parent_id TEXT NOT NULL DEFAULT '',
  image_url TEXT NOT NULL DEFAULT '',
  product_count INTEGER NOT NULL DEFAULT 0,
  subcategories JSONB NOT NULL DEFAULT '[]'::jsonb,
  sort_order INTEGER NOT NULL DEFAULT 0,
  is_active BOOLEAN NOT NULL DEFAULT TRUE,
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS public.banners (
  id TEXT PRIMARY KEY DEFAULT gen_random_uuid()::TEXT,
  title TEXT NOT NULL,
  subtitle TEXT NOT NULL DEFAULT '',
  button_text TEXT NOT NULL DEFAULT 'Shop Now',
  target_category TEXT NOT NULL DEFAULT 'men',
  link_url TEXT NOT NULL DEFAULT '',
  image_url TEXT NOT NULL DEFAULT '',
  sort_order INTEGER NOT NULL DEFAULT 0,
  is_active BOOLEAN NOT NULL DEFAULT TRUE,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS public.flash_sales (
  id TEXT PRIMARY KEY DEFAULT gen_random_uuid()::TEXT,
  title TEXT NOT NULL DEFAULT 'Flash Sale',
  start_time_ms BIGINT NOT NULL DEFAULT 0,
  end_time_ms BIGINT NOT NULL DEFAULT 0,
  is_manually_active BOOLEAN NOT NULL DEFAULT TRUE,
  status TEXT NOT NULL DEFAULT 'scheduled',
  items_json TEXT NOT NULL DEFAULT '[]',
  created_at_ms BIGINT NOT NULL DEFAULT 0,
  updated_at_ms BIGINT NOT NULL DEFAULT 0,
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS public.coupons (
  code TEXT PRIMARY KEY,
  discount_type TEXT NOT NULL DEFAULT 'PERCENTAGE',
  discount_value DOUBLE PRECISION NOT NULL DEFAULT 0,
  min_order_amount DOUBLE PRECISION NOT NULL DEFAULT 0,
  max_discount DOUBLE PRECISION NOT NULL DEFAULT 0,
  expiry_date TEXT NOT NULL DEFAULT '31 Dec 2026',
  expires_at TIMESTAMPTZ,
  usage_limit INTEGER NOT NULL DEFAULT 100,
  used_count INTEGER NOT NULL DEFAULT 0,
  is_active BOOLEAN NOT NULL DEFAULT TRUE,
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
ALTER TABLE public.coupons ADD COLUMN IF NOT EXISTS used_count INTEGER NOT NULL DEFAULT 0;

CREATE TABLE IF NOT EXISTS public.store_settings (
  id INTEGER PRIMARY KEY DEFAULT 1,
  whatsapp_number TEXT NOT NULL DEFAULT '03413399629',
  support_email TEXT NOT NULL DEFAULT 'info@arshadcollection.store',
  currency_symbol TEXT NOT NULL DEFAULT 'PKR',
  default_delivery_fee DOUBLE PRECISION NOT NULL DEFAULT 200,
  free_delivery_threshold DOUBLE PRECISION NOT NULL DEFAULT 3000,
  is_free_delivery_enabled BOOLEAN NOT NULL DEFAULT TRUE,
  free_delivery_progress_message TEXT NOT NULL DEFAULT 'Add {amount} more for FREE Delivery.',
  free_delivery_unlocked_message TEXT NOT NULL DEFAULT 'Congratulations! You have unlocked FREE Delivery!',
  is_maintenance_mode BOOLEAN NOT NULL DEFAULT FALSE,
  about_text TEXT NOT NULL DEFAULT '',
  tagline TEXT NOT NULL DEFAULT 'Style • Quality • Trust',
  owner_name TEXT NOT NULL DEFAULT 'Arshad Ahmed',
  store_location TEXT NOT NULL DEFAULT 'Mithi, Tharparkar, Sindh, Pakistan',
  website_url TEXT NOT NULL DEFAULT 'https://www.arshadcollection.store',
  is_cod_enabled BOOLEAN NOT NULL DEFAULT TRUE,
  is_bank_transfer_enabled BOOLEAN NOT NULL DEFAULT TRUE,
  is_jazzcash_enabled BOOLEAN NOT NULL DEFAULT TRUE,
  is_easypaisa_enabled BOOLEAN NOT NULL DEFAULT TRUE,
  bank_name TEXT NOT NULL DEFAULT 'Meezan Bank / HBL / UBL',
  bank_account_title TEXT NOT NULL DEFAULT 'Arshad Collection',
  bank_account_number TEXT NOT NULL DEFAULT '',
  bank_iban TEXT NOT NULL DEFAULT '',
  jazzcash_number TEXT NOT NULL DEFAULT '0341-3399629',
  jazzcash_account_title TEXT NOT NULL DEFAULT 'Arshad Collection',
  easypaisa_number TEXT NOT NULL DEFAULT '0341-3399629',
  easypaisa_account_title TEXT NOT NULL DEFAULT 'Arshad Collection',
  payment_instructions TEXT NOT NULL DEFAULT 'WhatsApp payment screenshot for instant verification.',
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
INSERT INTO public.store_settings (id) VALUES (1) ON CONFLICT (id) DO NOTHING;

-- 2. Couriers Master Table (seeded with Pakistani courier partners)
CREATE TABLE IF NOT EXISTS public.couriers (
  id TEXT PRIMARY KEY DEFAULT gen_random_uuid()::TEXT,
  code TEXT UNIQUE NOT NULL,
  name TEXT NOT NULL,
  tracking_url_template TEXT NOT NULL DEFAULT '',
  logo_url TEXT NOT NULL DEFAULT '',
  helpline TEXT NOT NULL DEFAULT '',
  is_custom BOOLEAN NOT NULL DEFAULT FALSE,
  is_active BOOLEAN NOT NULL DEFAULT TRUE,
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

INSERT INTO public.couriers (code, name, tracking_url_template, logo_url, helpline, is_custom, is_active) VALUES
  ('TCS', 'TCS Express', 'https://www.tcsexpress.com/track/{tracking}', 'tcs', '021-111-123-456', FALSE, TRUE),
  ('LEOPARDS', 'Leopards Courier', 'https://leopardscourier.com/tracking/{tracking}', 'leopards', '021-111-300-786', FALSE, TRUE),
  ('PAKPOST', 'Pakistan Post (UMS / EMS)', 'https://ep.gov.pk/', 'pakpost', '111-111-117', FALSE, TRUE),
  ('TRAX', 'Trax Logistics', 'https://trax.pk/tracking/{tracking}', 'trax', '021-111-118-729', FALSE, TRUE),
  ('CALLCOURIER', 'Call Courier', 'https://callcourier.com.pk/tracking/{tracking}', 'callcourier', '042-111-786-227', FALSE, TRUE),
  ('POSTEX', 'PostEx', 'https://postex.pk/tracking/{tracking}', 'postex', '042-325-000-00', FALSE, TRUE),
  ('MNP', 'M&P Express Logistics', 'https://mulphilog.com/tracking/{tracking}', 'mnp', '021-111-202-020', FALSE, TRUE)
ON CONFLICT (code) DO NOTHING;

-- 3. Orders, Order Items, Reviews, Returns, Deletions, Customers, Notifications, Device Tokens
CREATE TABLE IF NOT EXISTS public.orders (
  id BIGSERIAL PRIMARY KEY,
  order_number TEXT UNIQUE NOT NULL,
  user_id TEXT NOT NULL DEFAULT 'guest_user',
  customer_name TEXT NOT NULL DEFAULT '',
  customer_email TEXT NOT NULL DEFAULT '',
  customer_phone TEXT NOT NULL DEFAULT '',
  shipping_address TEXT NOT NULL DEFAULT '',
  city TEXT NOT NULL DEFAULT '',
  area TEXT NOT NULL DEFAULT '',
  postal_code TEXT NOT NULL DEFAULT '',
  delivery_instructions TEXT NOT NULL DEFAULT '',
  items_json JSONB NOT NULL DEFAULT '[]'::jsonb,
  notes TEXT NOT NULL DEFAULT '',
  subtotal DOUBLE PRECISION NOT NULL DEFAULT 0,
  discount DOUBLE PRECISION NOT NULL DEFAULT 0,
  delivery_fee DOUBLE PRECISION NOT NULL DEFAULT 200,
  total DOUBLE PRECISION NOT NULL DEFAULT 0,
  coupon_code TEXT NOT NULL DEFAULT '',
  status TEXT NOT NULL DEFAULT 'pending',
  order_source TEXT NOT NULL DEFAULT 'Android App',
  payment_method TEXT NOT NULL DEFAULT 'Cash on Delivery',
  payment_status TEXT NOT NULL DEFAULT 'Pending',
  courier TEXT NOT NULL DEFAULT '',
  tracking_number TEXT NOT NULL DEFAULT '',
  tracking_url TEXT NOT NULL DEFAULT '',
  current_location TEXT NOT NULL DEFAULT '',
  next_destination TEXT NOT NULL DEFAULT '',
  location_details TEXT NOT NULL DEFAULT '',
  shipment_notes TEXT NOT NULL DEFAULT '',
  estimated_delivery_date TEXT NOT NULL DEFAULT '',
  shipment_history_json JSONB NOT NULL DEFAULT '[]'::jsonb,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS public.order_items (
  id BIGSERIAL PRIMARY KEY,
  order_id TEXT NOT NULL DEFAULT '',
  order_number TEXT NOT NULL DEFAULT '',
  product_id BIGINT NOT NULL DEFAULT 0,
  product_name TEXT NOT NULL DEFAULT '',
  sku TEXT NOT NULL DEFAULT '',
  size TEXT NOT NULL DEFAULT '',
  color TEXT NOT NULL DEFAULT '',
  quantity INTEGER NOT NULL DEFAULT 1,
  unit_price DOUBLE PRECISION NOT NULL DEFAULT 0,
  image_res_name TEXT NOT NULL DEFAULT '',
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS public.notifications (
  id TEXT PRIMARY KEY DEFAULT gen_random_uuid()::TEXT,
  dedup_key TEXT NOT NULL DEFAULT '',
  title TEXT NOT NULL,
  message TEXT NOT NULL DEFAULT '',
  body TEXT NOT NULL DEFAULT '',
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

CREATE TABLE IF NOT EXISTS public.return_exchange_requests (
  id TEXT PRIMARY KEY DEFAULT gen_random_uuid()::TEXT,
  user_id TEXT NOT NULL DEFAULT '',
  order_number TEXT NOT NULL,
  customer_name TEXT NOT NULL DEFAULT '',
  customer_phone TEXT NOT NULL DEFAULT '',
  customer_email TEXT NOT NULL DEFAULT '',
  request_type TEXT NOT NULL DEFAULT 'EXCHANGE',
  reason TEXT NOT NULL DEFAULT '',
  details TEXT NOT NULL DEFAULT '',
  proof_urls JSONB NOT NULL DEFAULT '[]'::jsonb,
  status TEXT NOT NULL DEFAULT 'PENDING',
  admin_notes TEXT NOT NULL DEFAULT '',
  created_at_ms BIGINT NOT NULL DEFAULT 0,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
ALTER TABLE public.return_exchange_requests ADD COLUMN IF NOT EXISTS user_id TEXT NOT NULL DEFAULT '';
ALTER TABLE public.return_exchange_requests ADD COLUMN IF NOT EXISTS proof_urls JSONB NOT NULL DEFAULT '[]'::jsonb;

CREATE TABLE IF NOT EXISTS public.account_deletion_requests (
  id TEXT PRIMARY KEY DEFAULT gen_random_uuid()::TEXT,
  user_id TEXT NOT NULL DEFAULT '',
  user_email TEXT NOT NULL DEFAULT '',
  username TEXT NOT NULL DEFAULT '',
  reason TEXT NOT NULL DEFAULT '',
  status TEXT NOT NULL DEFAULT 'PENDING_REVIEW',
  admin_notes TEXT NOT NULL DEFAULT '',
  created_at_ms BIGINT NOT NULL DEFAULT 0,
  reviewed_at_ms BIGINT,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS public.product_reviews (
  id TEXT PRIMARY KEY DEFAULT gen_random_uuid()::TEXT,
  product_id BIGINT NOT NULL DEFAULT 0,
  product_supabase_id TEXT NOT NULL DEFAULT '',
  customer_name TEXT NOT NULL DEFAULT 'Customer',
  rating DOUBLE PRECISION NOT NULL DEFAULT 5.0,
  review_text TEXT NOT NULL DEFAULT '',
  is_verified_purchase BOOLEAN NOT NULL DEFAULT TRUE,
  is_approved BOOLEAN NOT NULL DEFAULT TRUE,
  created_at_ms BIGINT NOT NULL DEFAULT 0,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS public.customer_profiles (
  uid TEXT PRIMARY KEY,
  email TEXT NOT NULL DEFAULT '',
  username TEXT NOT NULL DEFAULT '',
  full_name TEXT NOT NULL DEFAULT '',
  phone TEXT NOT NULL DEFAULT '',
  city TEXT NOT NULL DEFAULT '',
  area TEXT NOT NULL DEFAULT '',
  address TEXT NOT NULL DEFAULT '',
  total_orders INTEGER NOT NULL DEFAULT 0,
  total_spend DOUBLE PRECISION NOT NULL DEFAULT 0,
  last_order_at_ms BIGINT NOT NULL DEFAULT 0,
  created_at_ms BIGINT NOT NULL DEFAULT 0,
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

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

-- 4. App Customer Persistence Tables (Cart, Wishlist, Saved Addresses, Product Alerts)
CREATE TABLE IF NOT EXISTS public.cart_items (
  id TEXT PRIMARY KEY DEFAULT gen_random_uuid()::TEXT,
  user_id TEXT NOT NULL,
  product_id TEXT NOT NULL DEFAULT '',
  product_numeric_id BIGINT NOT NULL DEFAULT 0,
  selected_size TEXT NOT NULL DEFAULT '',
  selected_color TEXT NOT NULL DEFAULT '',
  quantity INTEGER NOT NULL DEFAULT 1 CHECK (quantity > 0),
  added_at_ms BIGINT NOT NULL DEFAULT 0,
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  UNIQUE (user_id, product_id, selected_size, selected_color)
);

CREATE TABLE IF NOT EXISTS public.wishlist_items (
  id TEXT PRIMARY KEY DEFAULT gen_random_uuid()::TEXT,
  user_id TEXT NOT NULL,
  product_id TEXT NOT NULL DEFAULT '',
  product_numeric_id BIGINT NOT NULL DEFAULT 0,
  added_at_ms BIGINT NOT NULL DEFAULT 0,
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  UNIQUE (user_id, product_id)
);

CREATE TABLE IF NOT EXISTS public.saved_addresses (
  user_uid TEXT PRIMARY KEY,
  full_name TEXT NOT NULL DEFAULT '',
  phone TEXT NOT NULL DEFAULT '',
  email TEXT NOT NULL DEFAULT '',
  address TEXT NOT NULL DEFAULT '',
  city TEXT NOT NULL DEFAULT 'Karachi',
  area TEXT NOT NULL DEFAULT '',
  postal_code TEXT NOT NULL DEFAULT '',
  is_default BOOLEAN NOT NULL DEFAULT TRUE,
  updated_at_ms BIGINT NOT NULL DEFAULT 0,
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS public.product_alerts (
  id TEXT PRIMARY KEY DEFAULT gen_random_uuid()::TEXT,
  user_uid TEXT NOT NULL,
  product_id TEXT NOT NULL DEFAULT '',
  product_numeric_id BIGINT NOT NULL DEFAULT 0,
  product_name TEXT NOT NULL DEFAULT '',
  alert_type TEXT NOT NULL DEFAULT 'PRICE_DROP',
  target_price DOUBLE PRECISION NOT NULL DEFAULT 0,
  current_price DOUBLE PRECISION NOT NULL DEFAULT 0,
  is_active BOOLEAN NOT NULL DEFAULT TRUE,
  created_at_ms BIGINT NOT NULL DEFAULT 0,
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  UNIQUE (user_uid, product_id, alert_type)
);

-- 5. Spin & Win Tables + Seed Configuration
CREATE TABLE IF NOT EXISTS public.spin_settings (
  id INTEGER PRIMARY KEY DEFAULT 1,
  enabled BOOLEAN NOT NULL DEFAULT TRUE,
  show_on_homepage BOOLEAN NOT NULL DEFAULT TRUE,
  campaign_start TIMESTAMPTZ,
  campaign_end TIMESTAMPTZ,
  cooldown_hours INTEGER NOT NULL DEFAULT 24,
  coupon_validity_days INTEGER NOT NULL DEFAULT 7,
  min_order_amount DOUBLE PRECISION NOT NULL DEFAULT 1500,
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
INSERT INTO public.spin_settings (id, enabled, show_on_homepage, cooldown_hours, coupon_validity_days, min_order_amount)
VALUES (1, TRUE, TRUE, 24, 7, 1500)
ON CONFLICT (id) DO NOTHING;

CREATE TABLE IF NOT EXISTS public.spin_prizes (
  id INTEGER PRIMARY KEY,
  label TEXT NOT NULL,
  result_kind TEXT NOT NULL,
  discount_percent DOUBLE PRECISION NOT NULL DEFAULT 0,
  weight INTEGER NOT NULL DEFAULT 10,
  is_active BOOLEAN NOT NULL DEFAULT TRUE
);

INSERT INTO public.spin_prizes (id, label, result_kind, discount_percent, weight, is_active) VALUES
  (0, '5% OFF', 'percent', 5, 30, TRUE),
  (1, '10% OFF', 'percent', 10, 25, TRUE),
  (2, '15% OFF', 'percent', 15, 15, TRUE),
  (3, '20% OFF', 'percent', 20, 8, TRUE),
  (4, 'FREE DELIVERY', 'free_delivery', 0, 12, TRUE),
  (5, 'RETRY', 'retry', 0, 10, TRUE)
ON CONFLICT (id) DO NOTHING;

CREATE TABLE IF NOT EXISTS public.spin_attempts (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id UUID NOT NULL,
  prize_id INTEGER,
  result_kind TEXT NOT NULL,
  label TEXT NOT NULL,
  coupon_code TEXT,
  spun_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS public.spin_coupons (
  code TEXT PRIMARY KEY,
  user_id UUID NOT NULL,
  spin_id UUID,
  kind TEXT NOT NULL,
  discount_percent DOUBLE PRECISION NOT NULL DEFAULT 0,
  min_order_amount DOUBLE PRECISION NOT NULL DEFAULT 0,
  expires_at TIMESTAMPTZ NOT NULL,
  is_used BOOLEAN NOT NULL DEFAULT FALSE,
  used_at TIMESTAMPTZ,
  order_id TEXT
);

-- 6. Two-Way API Synchronization Infrastructure (Website DB <-> App DB)
CREATE TABLE IF NOT EXISTS public.sync_id_mappings (
  entity_type TEXT NOT NULL,
  app_id TEXT NOT NULL,
  website_id TEXT NOT NULL,
  last_synced_hash TEXT NOT NULL DEFAULT '',
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  PRIMARY KEY (entity_type, app_id),
  UNIQUE (entity_type, website_id)
);

CREATE TABLE IF NOT EXISTS public.sync_outbox (
  id BIGSERIAL PRIMARY KEY,
  idempotency_key TEXT UNIQUE NOT NULL,
  direction TEXT NOT NULL DEFAULT 'app_to_website',
  entity_type TEXT NOT NULL,
  entity_id TEXT NOT NULL,
  operation TEXT NOT NULL,
  payload JSONB NOT NULL DEFAULT '{}'::jsonb,
  status TEXT NOT NULL DEFAULT 'pending',
  attempts INTEGER NOT NULL DEFAULT 0,
  next_retry_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  last_error TEXT NOT NULL DEFAULT '',
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS public.sync_watermarks (
  stream_key TEXT PRIMARY KEY,
  last_cursor TEXT NOT NULL DEFAULT '',
  last_synced_at TIMESTAMPTZ,
  records_synced BIGINT NOT NULL DEFAULT 0,
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS public.sync_audit_logs (
  id BIGSERIAL PRIMARY KEY,
  direction TEXT NOT NULL,
  entity_type TEXT NOT NULL,
  entity_id TEXT NOT NULL,
  action TEXT NOT NULL,
  status TEXT NOT NULL,
  details JSONB NOT NULL DEFAULT '{}'::jsonb,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 7. Role Helpers & Atomic Functions
CREATE TABLE IF NOT EXISTS public.user_roles (
  user_id UUID PRIMARY KEY,
  role TEXT NOT NULL DEFAULT 'customer',
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

ALTER TABLE public.user_roles ENABLE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS "Own role read" ON public.user_roles;
CREATE POLICY "Own role read" ON public.user_roles
  FOR SELECT TO authenticated
  USING (auth.uid() = user_id);

CREATE OR REPLACE FUNCTION public.is_arshad_admin()
RETURNS BOOLEAN
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
  SELECT (
    auth.role() = 'service_role'
    OR COALESCE((auth.jwt() -> 'app_metadata' ->> 'role'), '') = 'admin'
    OR LOWER(COALESCE(auth.jwt() ->> 'email', '')) IN (
      'info@arshadcollection.store',
      'info.arshadcollection@gmail.com'
    )
    OR EXISTS (
      SELECT 1 FROM public.user_roles ur
      WHERE ur.user_id = auth.uid() AND LOWER(ur.role) = 'admin'
    )
  );
$$;
GRANT EXECUTE ON FUNCTION public.is_arshad_admin() TO anon, authenticated, service_role;

CREATE OR REPLACE FUNCTION public.touch_updated_at()
RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
  NEW.updated_at = NOW();
  RETURN NEW;
END;
$$;

CREATE OR REPLACE FUNCTION public.set_sync_source(p_source TEXT)
RETURNS VOID
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
BEGIN
  PERFORM set_config('app.sync_source', COALESCE(p_source, ''), TRUE);
END;
$$;
REVOKE ALL ON FUNCTION public.set_sync_source(TEXT) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.set_sync_source(TEXT) TO service_role;

CREATE OR REPLACE FUNCTION public.enqueue_app_sync_outbox()
RETURNS TRIGGER
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
  v_source TEXT := COALESCE(current_setting('app.sync_source', TRUE), '');
  v_entity_type TEXT;
  v_entity_id TEXT;
  v_operation TEXT := LOWER(TG_OP);
  v_payload JSONB;
  v_key TEXT;
BEGIN
  -- Suppress re-queueing when change originated from inbound website synchronization
  IF v_source IN ('website_sync', 'two_way_sync') THEN
    RETURN COALESCE(NEW, OLD);
  END IF;

  v_entity_type := TG_TABLE_NAME;
  IF TG_OP = 'DELETE' THEN
    v_payload := to_jsonb(OLD);
  ELSE
    v_payload := to_jsonb(NEW);
  END IF;

  v_entity_id := COALESCE(
    v_payload ->> 'order_number',
    v_payload ->> 'uid',
    v_payload ->> 'code',
    v_payload ->> 'id',
    gen_random_uuid()::TEXT
  );

  v_key := md5(v_entity_type || ':' || v_entity_id || ':' || v_operation || ':' || floor(EXTRACT(EPOCH FROM clock_timestamp()) * 1000)::TEXT);

  INSERT INTO public.sync_outbox (idempotency_key, direction, entity_type, entity_id, operation, payload, status)
  VALUES (v_key, 'app_to_website', v_entity_type, v_entity_id, v_operation, v_payload, 'pending')
  ON CONFLICT (idempotency_key) DO NOTHING;

  RETURN COALESCE(NEW, OLD);
END;
$$;

CREATE OR REPLACE FUNCTION public.deduct_product_stock_safe(p_product_id TEXT, p_quantity INTEGER)
RETURNS BOOLEAN
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
  v_updated INTEGER := 0;
BEGIN
  IF COALESCE(p_product_id, '') = '' OR COALESCE(p_quantity, 0) <= 0 THEN
    RETURN FALSE;
  END IF;
  UPDATE public.products
  SET stock = stock - p_quantity,
      updated_at = NOW()
  WHERE id = p_product_id AND stock >= p_quantity;
  GET DIAGNOSTICS v_updated = ROW_COUNT;
  RETURN v_updated > 0;
END;
$$;
REVOKE ALL ON FUNCTION public.deduct_product_stock_safe(TEXT, INTEGER) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.deduct_product_stock_safe(TEXT, INTEGER) TO service_role;

CREATE OR REPLACE FUNCTION public.decrement_coupon_usage(p_code TEXT)
RETURNS BOOLEAN
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
  v_updated INTEGER := 0;
BEGIN
  IF COALESCE(TRIM(p_code), '') = '' THEN
    RETURN FALSE;
  END IF;
  UPDATE public.coupons
  SET usage_limit = GREATEST(0, usage_limit - 1),
      used_count = COALESCE(used_count, 0) + 1,
      updated_at = NOW()
  WHERE UPPER(code) = UPPER(TRIM(p_code))
    AND is_active = TRUE
    AND usage_limit > 0;
  GET DIAGNOSTICS v_updated = ROW_COUNT;
  RETURN v_updated > 0;
END;
$$;
REVOKE ALL ON FUNCTION public.decrement_coupon_usage(TEXT) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.decrement_coupon_usage(TEXT) TO service_role;

-- 8. Spin & Win RPCs
CREATE OR REPLACE FUNCTION public.spin_status()
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
  v_settings public.spin_settings%ROWTYPE;
  v_uid UUID := auth.uid();
  v_last_spin TIMESTAMPTZ;
  v_next_spin TIMESTAMPTZ;
  v_now TIMESTAMPTZ := NOW();
  v_can_spin BOOLEAN := FALSE;
BEGIN
  SELECT * INTO v_settings FROM public.spin_settings WHERE id = 1;
  IF NOT FOUND THEN
    RETURN jsonb_build_object('enabled', FALSE, 'show_on_homepage', FALSE, 'can_spin', FALSE);
  END IF;

  IF v_uid IS NOT NULL THEN
    SELECT MAX(spun_at) INTO v_last_spin FROM public.spin_attempts WHERE user_id = v_uid;
    IF v_last_spin IS NOT NULL THEN
      v_next_spin := v_last_spin + make_interval(hours => GREATEST(1, v_settings.cooldown_hours));
    END IF;
  END IF;

  v_can_spin := (
    v_settings.enabled = TRUE
    AND (v_settings.campaign_start IS NULL OR v_now >= v_settings.campaign_start)
    AND (v_settings.campaign_end IS NULL OR v_now <= v_settings.campaign_end)
    AND v_uid IS NOT NULL
    AND (v_next_spin IS NULL OR v_now >= v_next_spin)
  );

  RETURN jsonb_build_object(
    'enabled', v_settings.enabled,
    'show_on_homepage', v_settings.show_on_homepage,
    'campaign_start', v_settings.campaign_start,
    'campaign_end', v_settings.campaign_end,
    'last_spin_at', v_last_spin,
    'next_spin_at', v_next_spin,
    'can_spin', v_can_spin
  );
END;
$$;
GRANT EXECUTE ON FUNCTION public.spin_status() TO anon, authenticated, service_role;

CREATE OR REPLACE FUNCTION public.spin_wheel()
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
  v_uid UUID := auth.uid();
  v_settings public.spin_settings%ROWTYPE;
  v_now TIMESTAMPTZ := NOW();
  v_last_spin TIMESTAMPTZ;
  v_next_spin TIMESTAMPTZ;
  v_total_weight INTEGER := 0;
  v_pick DOUBLE PRECISION;
  v_running INTEGER := 0;
  v_prize public.spin_prizes%ROWTYPE;
  v_spin_id UUID := gen_random_uuid();
  v_coupon_code TEXT;
  v_coupon_expires TIMESTAMPTZ;
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('error', 'LOGIN_REQUIRED');
  END IF;

  SELECT * INTO v_settings FROM public.spin_settings WHERE id = 1;
  IF NOT FOUND OR v_settings.enabled = FALSE THEN
    RETURN jsonb_build_object('error', 'SPIN_DISABLED');
  END IF;
  IF v_settings.campaign_start IS NOT NULL AND v_now < v_settings.campaign_start THEN
    RETURN jsonb_build_object('error', 'CAMPAIGN_NOT_STARTED');
  END IF;
  IF v_settings.campaign_end IS NOT NULL AND v_now > v_settings.campaign_end THEN
    RETURN jsonb_build_object('error', 'CAMPAIGN_ENDED');
  END IF;

  SELECT MAX(spun_at) INTO v_last_spin FROM public.spin_attempts WHERE user_id = v_uid;
  IF v_last_spin IS NOT NULL THEN
    v_next_spin := v_last_spin + make_interval(hours => GREATEST(1, v_settings.cooldown_hours));
    IF v_now < v_next_spin THEN
      RETURN jsonb_build_object('error', 'COOLDOWN:' || to_char(v_next_spin AT TIME ZONE 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS"Z"'));
    END IF;
  END IF;

  SELECT COALESCE(SUM(weight), 0) INTO v_total_weight FROM public.spin_prizes WHERE is_active = TRUE AND weight > 0;
  IF v_total_weight <= 0 THEN
    RETURN jsonb_build_object('error', 'SPIN_DISABLED');
  END IF;

  v_pick := random() * v_total_weight;
  FOR v_prize IN SELECT * FROM public.spin_prizes WHERE is_active = TRUE AND weight > 0 ORDER BY id LOOP
    v_running := v_running + v_prize.weight;
    IF v_pick <= v_running THEN
      EXIT;
    END IF;
  END LOOP;

  IF v_prize.result_kind <> 'retry' THEN
    v_coupon_code := 'ACSPIN-' || UPPER(SUBSTRING(REPLACE(gen_random_uuid()::TEXT, '-', '') FROM 1 FOR 6));
    v_coupon_expires := v_now + make_interval(days => GREATEST(1, v_settings.coupon_validity_days));
    INSERT INTO public.spin_coupons (code, user_id, spin_id, kind, discount_percent, min_order_amount, expires_at)
    VALUES (v_coupon_code, v_uid, v_spin_id, v_prize.result_kind, v_prize.discount_percent, v_settings.min_order_amount, v_coupon_expires);
  END IF;

  INSERT INTO public.spin_attempts (id, user_id, prize_id, result_kind, label, coupon_code, spun_at)
  VALUES (v_spin_id, v_uid, v_prize.id, v_prize.result_kind, v_prize.label, v_coupon_code, v_now);

  v_next_spin := v_now + make_interval(hours => GREATEST(1, v_settings.cooldown_hours));

  RETURN jsonb_build_object(
    'spin_id', v_spin_id::TEXT,
    'result_kind', v_prize.result_kind,
    'label', v_prize.label,
    'coupon_code', v_coupon_code,
    'coupon_expires_at', v_coupon_expires,
    'next_spin_at', v_next_spin
  );
END;
$$;
GRANT EXECUTE ON FUNCTION public.spin_wheel() TO authenticated, service_role;

CREATE OR REPLACE FUNCTION public.validate_spin_coupon(p_code TEXT, p_subtotal DOUBLE PRECISION, p_shipping DOUBLE PRECISION)
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
  v_uid UUID := auth.uid();
  v_coupon public.spin_coupons%ROWTYPE;
  v_discount DOUBLE PRECISION := 0;
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('error', 'LOGIN_REQUIRED');
  END IF;

  SELECT * INTO v_coupon
  FROM public.spin_coupons
  WHERE UPPER(code) = UPPER(TRIM(COALESCE(p_code, ''))) AND user_id = v_uid;

  IF NOT FOUND THEN
    RETURN jsonb_build_object('error', 'COUPON_INVALID');
  END IF;
  IF v_coupon.is_used THEN
    RETURN jsonb_build_object('error', 'COUPON_USED');
  END IF;
  IF NOW() > v_coupon.expires_at THEN
    RETURN jsonb_build_object('error', 'COUPON_EXPIRED');
  END IF;
  IF COALESCE(p_subtotal, 0) < v_coupon.min_order_amount THEN
    RETURN jsonb_build_object('error', 'COUPON_MIN_ORDER:' || v_coupon.min_order_amount::TEXT);
  END IF;

  IF v_coupon.kind = 'free_delivery' THEN
    v_discount := GREATEST(0, COALESCE(p_shipping, 0));
  ELSE
    v_discount := LEAST(COALESCE(p_subtotal, 0), COALESCE(p_subtotal, 0) * (v_coupon.discount_percent / 100.0));
  END IF;

  RETURN jsonb_build_object(
    'code', v_coupon.code,
    'kind', v_coupon.kind,
    'discount', v_discount
  );
END;
$$;
GRANT EXECUTE ON FUNCTION public.validate_spin_coupon(TEXT, DOUBLE PRECISION, DOUBLE PRECISION) TO authenticated, service_role;

CREATE OR REPLACE FUNCTION public.redeem_spin_coupon(p_code TEXT, p_order_id TEXT)
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
  v_uid UUID := auth.uid();
  v_coupon public.spin_coupons%ROWTYPE;
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('error', 'LOGIN_REQUIRED');
  END IF;

  SELECT * INTO v_coupon
  FROM public.spin_coupons
  WHERE UPPER(code) = UPPER(TRIM(COALESCE(p_code, ''))) AND user_id = v_uid
  FOR UPDATE;

  IF NOT FOUND THEN
    RETURN jsonb_build_object('error', 'COUPON_INVALID');
  END IF;
  IF v_coupon.is_used THEN
    RETURN jsonb_build_object('error', 'COUPON_USED');
  END IF;
  IF NOW() > v_coupon.expires_at THEN
    RETURN jsonb_build_object('error', 'COUPON_EXPIRED');
  END IF;

  UPDATE public.spin_coupons
  SET is_used = TRUE,
      used_at = NOW(),
      order_id = COALESCE(p_order_id, '')
  WHERE code = v_coupon.code;

  RETURN jsonb_build_object('ok', TRUE, 'code', v_coupon.code);
END;
$$;
GRANT EXECUTE ON FUNCTION public.redeem_spin_coupon(TEXT, TEXT) TO authenticated, service_role;

-- 9. Indexes & Updated-At + Outbox Triggers
CREATE INDEX IF NOT EXISTS idx_cart_items_user ON public.cart_items (user_id);
CREATE INDEX IF NOT EXISTS idx_wishlist_items_user ON public.wishlist_items (user_id);
CREATE INDEX IF NOT EXISTS idx_product_alerts_user ON public.product_alerts (user_uid);
CREATE INDEX IF NOT EXISTS idx_spin_attempts_user ON public.spin_attempts (user_id, spun_at DESC);
CREATE INDEX IF NOT EXISTS idx_spin_coupons_user ON public.spin_coupons (user_id);
CREATE INDEX IF NOT EXISTS idx_sync_outbox_pending ON public.sync_outbox (status, next_retry_at);

DO $$
DECLARE tbl TEXT;
BEGIN
  FOREACH tbl IN ARRAY ARRAY[
    'couriers', 'cart_items', 'wishlist_items', 'saved_addresses', 'product_alerts',
    'spin_settings', 'sync_id_mappings', 'sync_outbox', 'sync_watermarks'
  ] LOOP
    EXECUTE format('DROP TRIGGER IF EXISTS trg_touch_%I ON public.%I;', tbl, tbl);
    EXECUTE format('CREATE TRIGGER trg_touch_%I BEFORE UPDATE ON public.%I FOR EACH ROW EXECUTE FUNCTION public.touch_updated_at();', tbl, tbl);
  END LOOP;

  FOREACH tbl IN ARRAY ARRAY[
    'orders', 'order_items', 'customer_profiles', 'product_reviews',
    'return_exchange_requests', 'account_deletion_requests', 'products', 'coupons'
  ] LOOP
    EXECUTE format('DROP TRIGGER IF EXISTS trg_sync_outbox_%I ON public.%I;', tbl, tbl);
    EXECUTE format('CREATE TRIGGER trg_sync_outbox_%I AFTER INSERT OR UPDATE OR DELETE ON public.%I FOR EACH ROW EXECUTE FUNCTION public.enqueue_app_sync_outbox();', tbl, tbl);
  END LOOP;
END $$;

-- 10. Row Level Security for New Tables
DO $$
DECLARE tbl TEXT;
DECLARE pol RECORD;
BEGIN
  FOREACH tbl IN ARRAY ARRAY[
    'couriers', 'cart_items', 'wishlist_items', 'saved_addresses', 'product_alerts',
    'spin_settings', 'spin_prizes', 'spin_attempts', 'spin_coupons',
    'sync_id_mappings', 'sync_outbox', 'sync_watermarks', 'sync_audit_logs'
  ] LOOP
    EXECUTE format('ALTER TABLE public.%I REPLICA IDENTITY FULL;', tbl);
    EXECUTE format('ALTER TABLE public.%I ENABLE ROW LEVEL SECURITY;', tbl);
    FOR pol IN SELECT policyname FROM pg_policies WHERE schemaname = 'public' AND tablename = tbl LOOP
      EXECUTE format('DROP POLICY IF EXISTS %I ON public.%I;', pol.policyname, tbl);
    END LOOP;
  END LOOP;
END $$;

-- Couriers: Public read, Admin write
GRANT SELECT ON TABLE public.couriers TO anon, authenticated, service_role;
GRANT INSERT, UPDATE, DELETE ON TABLE public.couriers TO authenticated, service_role;
CREATE POLICY "Public read couriers" ON public.couriers FOR SELECT TO anon, authenticated USING (TRUE);
CREATE POLICY "Admin manage couriers" ON public.couriers FOR ALL TO authenticated USING (public.is_arshad_admin()) WITH CHECK (public.is_arshad_admin());

-- User-scoped tables: owner or admin
GRANT SELECT, INSERT, UPDATE, DELETE ON TABLE public.cart_items TO authenticated, service_role;
CREATE POLICY "Own cart_items access" ON public.cart_items
  FOR ALL TO authenticated
  USING (auth.uid()::TEXT = user_id OR public.is_arshad_admin())
  WITH CHECK (auth.uid()::TEXT = user_id OR public.is_arshad_admin());

GRANT SELECT, INSERT, UPDATE, DELETE ON TABLE public.wishlist_items TO authenticated, service_role;
CREATE POLICY "Own wishlist_items access" ON public.wishlist_items
  FOR ALL TO authenticated
  USING (auth.uid()::TEXT = user_id OR public.is_arshad_admin())
  WITH CHECK (auth.uid()::TEXT = user_id OR public.is_arshad_admin());

GRANT SELECT, INSERT, UPDATE, DELETE ON TABLE public.saved_addresses TO authenticated, service_role;
CREATE POLICY "Own saved_addresses access" ON public.saved_addresses
  FOR ALL TO authenticated
  USING (auth.uid()::TEXT = user_uid OR public.is_arshad_admin())
  WITH CHECK (auth.uid()::TEXT = user_uid OR public.is_arshad_admin());

GRANT SELECT, INSERT, UPDATE, DELETE ON TABLE public.product_alerts TO authenticated, service_role;
CREATE POLICY "Own product_alerts access" ON public.product_alerts
  FOR ALL TO authenticated
  USING (auth.uid()::TEXT = user_uid OR public.is_arshad_admin())
  WITH CHECK (auth.uid()::TEXT = user_uid OR public.is_arshad_admin());

-- Spin tables
GRANT SELECT ON TABLE public.spin_settings TO anon, authenticated, service_role;
GRANT SELECT ON TABLE public.spin_prizes TO anon, authenticated, service_role;
GRANT SELECT ON TABLE public.spin_attempts TO authenticated, service_role;
GRANT SELECT ON TABLE public.spin_coupons TO authenticated, service_role;
CREATE POLICY "Public read spin_settings" ON public.spin_settings FOR SELECT TO anon, authenticated USING (TRUE);
CREATE POLICY "Admin manage spin_settings" ON public.spin_settings FOR ALL TO authenticated USING (public.is_arshad_admin()) WITH CHECK (public.is_arshad_admin());
CREATE POLICY "Public read spin_prizes" ON public.spin_prizes FOR SELECT TO anon, authenticated USING (TRUE);
CREATE POLICY "Admin manage spin_prizes" ON public.spin_prizes FOR ALL TO authenticated USING (public.is_arshad_admin()) WITH CHECK (public.is_arshad_admin());
CREATE POLICY "Own read spin_attempts" ON public.spin_attempts FOR SELECT TO authenticated USING (auth.uid() = user_id OR public.is_arshad_admin());
CREATE POLICY "Own read spin_coupons" ON public.spin_coupons FOR SELECT TO authenticated USING (auth.uid() = user_id OR public.is_arshad_admin());

-- Two-way sync tables: service_role / admin only
GRANT ALL ON TABLE public.sync_id_mappings, public.sync_outbox, public.sync_watermarks, public.sync_audit_logs TO service_role;
CREATE POLICY "Admin manage sync_id_mappings" ON public.sync_id_mappings FOR ALL TO authenticated USING (public.is_arshad_admin()) WITH CHECK (public.is_arshad_admin());
CREATE POLICY "Admin manage sync_outbox" ON public.sync_outbox FOR ALL TO authenticated USING (public.is_arshad_admin()) WITH CHECK (public.is_arshad_admin());
CREATE POLICY "Admin manage sync_watermarks" ON public.sync_watermarks FOR ALL TO authenticated USING (public.is_arshad_admin()) WITH CHECK (public.is_arshad_admin());
CREATE POLICY "Admin manage sync_audit_logs" ON public.sync_audit_logs FOR ALL TO authenticated USING (public.is_arshad_admin()) WITH CHECK (public.is_arshad_admin());

-- 11. Storage Buckets & Policies
DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_schema = 'storage' AND table_name = 'buckets') THEN
    INSERT INTO storage.buckets (id, name, public)
    VALUES
      ('products', 'products', TRUE),
      ('product-images', 'product-images', TRUE),
      ('banners', 'banners', TRUE),
      ('categories', 'categories', TRUE),
      ('avatars', 'avatars', TRUE),
      ('return-proofs', 'return-proofs', FALSE)
    ON CONFLICT (id) DO NOTHING;
  END IF;

  IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_schema = 'storage' AND table_name = 'objects') THEN
    DROP POLICY IF EXISTS "Public read media buckets" ON storage.objects;
    CREATE POLICY "Public read media buckets" ON storage.objects
      FOR SELECT TO anon, authenticated
      USING (bucket_id IN ('products', 'product-images', 'banners', 'categories', 'avatars'));

    DROP POLICY IF EXISTS "Admin write catalog media" ON storage.objects;
    CREATE POLICY "Admin write catalog media" ON storage.objects
      FOR ALL TO authenticated
      USING (bucket_id IN ('products', 'product-images', 'banners', 'categories') AND public.is_arshad_admin())
      WITH CHECK (bucket_id IN ('products', 'product-images', 'banners', 'categories') AND public.is_arshad_admin());

    DROP POLICY IF EXISTS "Customer upload own avatar or return proof" ON storage.objects;
    CREATE POLICY "Customer upload own avatar or return proof" ON storage.objects
      FOR INSERT TO authenticated
      WITH CHECK (
        bucket_id IN ('avatars', 'return-proofs')
        AND (storage.foldername(name))[1] = auth.uid()::TEXT
      );

    DROP POLICY IF EXISTS "Customer read own return proof" ON storage.objects;
    CREATE POLICY "Customer read own return proof" ON storage.objects
      FOR SELECT TO authenticated
      USING (
        bucket_id = 'return-proofs'
        AND ((storage.foldername(name))[1] = auth.uid()::TEXT OR public.is_arshad_admin())
      );
  END IF;
EXCEPTION
  WHEN insufficient_privilege THEN NULL;
END $$;

-- 12. Realtime Publication Enrollment (guarded against FOR ALL TABLES publications)
DO $$
DECLARE tbl TEXT;
BEGIN
  IF EXISTS (
    SELECT 1 FROM pg_publication
    WHERE pubname = 'supabase_realtime' AND puballtables = FALSE
  ) THEN
    FOREACH tbl IN ARRAY ARRAY[
      'products', 'categories', 'banners', 'flash_sales', 'coupons', 'store_settings',
      'couriers', 'orders', 'order_items', 'notifications', 'return_exchange_requests',
      'account_deletion_requests', 'product_reviews', 'customer_profiles',
      'cart_items', 'wishlist_items', 'saved_addresses', 'product_alerts'
    ] LOOP
      IF EXISTS (
        SELECT 1 FROM information_schema.tables WHERE table_schema = 'public' AND table_name = tbl
      ) AND NOT EXISTS (
        SELECT 1 FROM pg_publication_tables
        WHERE pubname = 'supabase_realtime' AND schemaname = 'public' AND tablename = tbl
      ) THEN
        EXECUTE format('ALTER PUBLICATION supabase_realtime ADD TABLE public.%I;', tbl);
      END IF;
    END LOOP;
  END IF;
EXCEPTION
  WHEN OTHERS THEN NULL;
END $$;

NOTIFY pgrst, 'reload schema';
