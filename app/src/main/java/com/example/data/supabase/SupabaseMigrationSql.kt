package com.example.data.supabase

/**
 * Schema metadata and server-aligned DDL definition for the central Arshad Collection
 * Supabase project (`supabase/migrations/20261116_central_catalog_sync.sql`), executed
 * automatically server-side via the `auto-migrate-sync` Edge Function and CI/CD pipeline.
 */
object SupabaseMigrationSql {
  val REQUIRED_TABLE_COLUMNS: Map<String, List<String>> = linkedMapOf(
    "products" to listOf(
      "id", "name", "slug", "category_id", "price", "sale_price", "stock",
      "images", "sizes", "colors", "is_featured", "is_best_seller", "is_new_arrival", "is_active"
    ),
    "categories" to listOf("id", "name", "slug", "image_url", "subcategories", "sort_order", "is_active"),
    "banners" to listOf("id", "title", "subtitle", "button_text", "target_category", "link_url", "image_url", "sort_order", "is_active"),
    "flash_sales" to listOf(
      "id", "title", "start_time_ms", "end_time_ms", "is_manually_active", "items_json", "created_at_ms", "updated_at_ms"
    ),
    "coupons" to listOf(
      "code", "discount_type", "discount_value", "min_order_amount", "max_discount", "expiry_date", "usage_limit", "is_active"
    ),
    "store_settings" to listOf(
      "id", "default_delivery_fee", "free_delivery_threshold", "is_free_delivery_enabled",
      "free_delivery_progress_message", "free_delivery_unlocked_message",
      "is_cod_enabled", "is_bank_transfer_enabled", "is_jazzcash_enabled", "is_easypaisa_enabled"
    ),
    "orders" to listOf(
      "order_number", "customer_name", "total", "status", "payment_method", "payment_status",
      "order_source", "courier", "tracking_number", "tracking_url", "items_json"
    ),
    "order_items" to listOf("order_id", "product_id", "product_name", "quantity", "unit_price"),
    "notifications" to listOf("id", "dedup_key", "title", "message", "type"),
    "return_exchange_requests" to listOf("id", "order_number", "customer_name", "request_type", "status"),
    "account_deletion_requests" to listOf("id", "user_id", "user_email", "username", "status"),
    "product_reviews" to listOf("id", "product_id", "customer_name", "rating", "review_text", "is_approved"),
    "customer_profiles" to listOf("uid", "email", "full_name", "phone", "city", "total_orders", "total_spend")
  )

  val CENTRAL_SYNC_SQL: String = """
CREATE EXTENSION IF NOT EXISTS pgcrypto;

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

ALTER TABLE public.products ADD COLUMN IF NOT EXISTS slug TEXT NOT NULL DEFAULT '';
ALTER TABLE public.products ADD COLUMN IF NOT EXISTS description TEXT NOT NULL DEFAULT '';
ALTER TABLE public.products ADD COLUMN IF NOT EXISTS short_description TEXT NOT NULL DEFAULT '';
ALTER TABLE public.products ADD COLUMN IF NOT EXISTS category_id TEXT NOT NULL DEFAULT 'men';
ALTER TABLE public.products ADD COLUMN IF NOT EXISTS subcategory_id TEXT NOT NULL DEFAULT '';
ALTER TABLE public.products ADD COLUMN IF NOT EXISTS brand TEXT NOT NULL DEFAULT 'Arshad Collection';
ALTER TABLE public.products ADD COLUMN IF NOT EXISTS sku TEXT NOT NULL DEFAULT '';
ALTER TABLE public.products ADD COLUMN IF NOT EXISTS images JSONB NOT NULL DEFAULT '[]'::jsonb;
ALTER TABLE public.products ADD COLUMN IF NOT EXISTS sale_price DOUBLE PRECISION;
ALTER TABLE public.products ADD COLUMN IF NOT EXISTS discount_price DOUBLE PRECISION;
ALTER TABLE public.products ADD COLUMN IF NOT EXISTS cost_price DOUBLE PRECISION;
ALTER TABLE public.products ADD COLUMN IF NOT EXISTS stock INTEGER NOT NULL DEFAULT 0;
ALTER TABLE public.products ADD COLUMN IF NOT EXISTS low_stock_threshold INTEGER NOT NULL DEFAULT 3;
ALTER TABLE public.products ADD COLUMN IF NOT EXISTS sizes JSONB NOT NULL DEFAULT '[]'::jsonb;
ALTER TABLE public.products ADD COLUMN IF NOT EXISTS colors JSONB NOT NULL DEFAULT '[]'::jsonb;
ALTER TABLE public.products ADD COLUMN IF NOT EXISTS tags JSONB NOT NULL DEFAULT '[]'::jsonb;
ALTER TABLE public.products ADD COLUMN IF NOT EXISTS rating DOUBLE PRECISION NOT NULL DEFAULT 4.8;
ALTER TABLE public.products ADD COLUMN IF NOT EXISTS review_count INTEGER NOT NULL DEFAULT 0;
ALTER TABLE public.products ADD COLUMN IF NOT EXISTS is_featured BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE public.products ADD COLUMN IF NOT EXISTS is_best_seller BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE public.products ADD COLUMN IF NOT EXISTS is_new_arrival BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE public.products ADD COLUMN IF NOT EXISTS is_active BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE public.products ADD COLUMN IF NOT EXISTS created_at TIMESTAMPTZ NOT NULL DEFAULT NOW();
ALTER TABLE public.products ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW();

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

ALTER TABLE public.categories ADD COLUMN IF NOT EXISTS slug TEXT NOT NULL DEFAULT '';
ALTER TABLE public.categories ADD COLUMN IF NOT EXISTS tagline TEXT NOT NULL DEFAULT '';
ALTER TABLE public.categories ADD COLUMN IF NOT EXISTS parent_id TEXT NOT NULL DEFAULT '';
ALTER TABLE public.categories ADD COLUMN IF NOT EXISTS image_url TEXT NOT NULL DEFAULT '';
ALTER TABLE public.categories ADD COLUMN IF NOT EXISTS product_count INTEGER NOT NULL DEFAULT 0;
ALTER TABLE public.categories ADD COLUMN IF NOT EXISTS subcategories JSONB NOT NULL DEFAULT '[]'::jsonb;
ALTER TABLE public.categories ADD COLUMN IF NOT EXISTS sort_order INTEGER NOT NULL DEFAULT 0;
ALTER TABLE public.categories ADD COLUMN IF NOT EXISTS is_active BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE public.categories ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW();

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

ALTER TABLE public.banners ADD COLUMN IF NOT EXISTS subtitle TEXT NOT NULL DEFAULT '';
ALTER TABLE public.banners ADD COLUMN IF NOT EXISTS button_text TEXT NOT NULL DEFAULT 'Shop Now';
ALTER TABLE public.banners ADD COLUMN IF NOT EXISTS target_category TEXT NOT NULL DEFAULT 'men';
ALTER TABLE public.banners ADD COLUMN IF NOT EXISTS link_url TEXT NOT NULL DEFAULT '';
ALTER TABLE public.banners ADD COLUMN IF NOT EXISTS image_url TEXT NOT NULL DEFAULT '';
ALTER TABLE public.banners ADD COLUMN IF NOT EXISTS sort_order INTEGER NOT NULL DEFAULT 0;
ALTER TABLE public.banners ADD COLUMN IF NOT EXISTS is_active BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE public.banners ADD COLUMN IF NOT EXISTS created_at TIMESTAMPTZ NOT NULL DEFAULT NOW();
ALTER TABLE public.banners ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW();

CREATE TABLE IF NOT EXISTS public.flash_sales (
  id TEXT PRIMARY KEY DEFAULT gen_random_uuid()::TEXT,
  title TEXT NOT NULL DEFAULT 'Flash Sale',
  start_time_ms BIGINT NOT NULL,
  end_time_ms BIGINT NOT NULL,
  is_manually_active BOOLEAN NOT NULL DEFAULT TRUE,
  status TEXT NOT NULL DEFAULT 'scheduled',
  items_json TEXT NOT NULL DEFAULT '[]',
  created_at_ms BIGINT NOT NULL DEFAULT 0,
  updated_at_ms BIGINT NOT NULL DEFAULT 0,
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

ALTER TABLE public.flash_sales ADD COLUMN IF NOT EXISTS title TEXT NOT NULL DEFAULT 'Flash Sale';
ALTER TABLE public.flash_sales ADD COLUMN IF NOT EXISTS start_time_ms BIGINT NOT NULL DEFAULT 0;
ALTER TABLE public.flash_sales ADD COLUMN IF NOT EXISTS end_time_ms BIGINT NOT NULL DEFAULT 0;
ALTER TABLE public.flash_sales ADD COLUMN IF NOT EXISTS is_manually_active BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE public.flash_sales ADD COLUMN IF NOT EXISTS status TEXT NOT NULL DEFAULT 'scheduled';
ALTER TABLE public.flash_sales ADD COLUMN IF NOT EXISTS items_json TEXT NOT NULL DEFAULT '[]';
ALTER TABLE public.flash_sales ADD COLUMN IF NOT EXISTS created_at_ms BIGINT NOT NULL DEFAULT 0;
ALTER TABLE public.flash_sales ADD COLUMN IF NOT EXISTS updated_at_ms BIGINT NOT NULL DEFAULT 0;
ALTER TABLE public.flash_sales ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW();

CREATE TABLE IF NOT EXISTS public.coupons (
  code TEXT PRIMARY KEY,
  discount_type TEXT NOT NULL DEFAULT 'PERCENTAGE',
  discount_value DOUBLE PRECISION NOT NULL DEFAULT 0,
  min_order_amount DOUBLE PRECISION NOT NULL DEFAULT 0,
  max_discount DOUBLE PRECISION NOT NULL DEFAULT 0,
  expiry_date TEXT NOT NULL DEFAULT '31 Dec 2026',
  usage_limit INTEGER NOT NULL DEFAULT 100,
  is_active BOOLEAN NOT NULL DEFAULT TRUE,
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

ALTER TABLE public.coupons ADD COLUMN IF NOT EXISTS discount_type TEXT NOT NULL DEFAULT 'PERCENTAGE';
ALTER TABLE public.coupons ADD COLUMN IF NOT EXISTS discount_value DOUBLE PRECISION NOT NULL DEFAULT 0;
ALTER TABLE public.coupons ADD COLUMN IF NOT EXISTS min_order_amount DOUBLE PRECISION NOT NULL DEFAULT 0;
ALTER TABLE public.coupons ADD COLUMN IF NOT EXISTS max_discount DOUBLE PRECISION NOT NULL DEFAULT 0;
ALTER TABLE public.coupons ADD COLUMN IF NOT EXISTS expiry_date TEXT NOT NULL DEFAULT '31 Dec 2026';
ALTER TABLE public.coupons ADD COLUMN IF NOT EXISTS usage_limit INTEGER NOT NULL DEFAULT 100;
ALTER TABLE public.coupons ADD COLUMN IF NOT EXISTS is_active BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE public.coupons ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW();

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

ALTER TABLE public.store_settings ADD COLUMN IF NOT EXISTS whatsapp_number TEXT NOT NULL DEFAULT '03413399629';
ALTER TABLE public.store_settings ADD COLUMN IF NOT EXISTS support_email TEXT NOT NULL DEFAULT 'info@arshadcollection.store';
ALTER TABLE public.store_settings ADD COLUMN IF NOT EXISTS currency_symbol TEXT NOT NULL DEFAULT 'PKR';
ALTER TABLE public.store_settings ADD COLUMN IF NOT EXISTS default_delivery_fee DOUBLE PRECISION NOT NULL DEFAULT 200;
ALTER TABLE public.store_settings ADD COLUMN IF NOT EXISTS free_delivery_threshold DOUBLE PRECISION NOT NULL DEFAULT 3000;
ALTER TABLE public.store_settings ADD COLUMN IF NOT EXISTS is_free_delivery_enabled BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE public.store_settings ADD COLUMN IF NOT EXISTS free_delivery_progress_message TEXT NOT NULL DEFAULT 'Add {amount} more for FREE Delivery.';
ALTER TABLE public.store_settings ADD COLUMN IF NOT EXISTS free_delivery_unlocked_message TEXT NOT NULL DEFAULT 'Congratulations! You have unlocked FREE Delivery!';
ALTER TABLE public.store_settings ADD COLUMN IF NOT EXISTS is_maintenance_mode BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE public.store_settings ADD COLUMN IF NOT EXISTS about_text TEXT NOT NULL DEFAULT '';
ALTER TABLE public.store_settings ADD COLUMN IF NOT EXISTS tagline TEXT NOT NULL DEFAULT 'Style • Quality • Trust';
ALTER TABLE public.store_settings ADD COLUMN IF NOT EXISTS owner_name TEXT NOT NULL DEFAULT 'Arshad Ahmed';
ALTER TABLE public.store_settings ADD COLUMN IF NOT EXISTS store_location TEXT NOT NULL DEFAULT 'Mithi, Tharparkar, Sindh, Pakistan';
ALTER TABLE public.store_settings ADD COLUMN IF NOT EXISTS website_url TEXT NOT NULL DEFAULT 'https://www.arshadcollection.store';
ALTER TABLE public.store_settings ADD COLUMN IF NOT EXISTS is_cod_enabled BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE public.store_settings ADD COLUMN IF NOT EXISTS is_bank_transfer_enabled BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE public.store_settings ADD COLUMN IF NOT EXISTS is_jazzcash_enabled BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE public.store_settings ADD COLUMN IF NOT EXISTS is_easypaisa_enabled BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE public.store_settings ADD COLUMN IF NOT EXISTS bank_name TEXT NOT NULL DEFAULT 'Meezan Bank / HBL / UBL';
ALTER TABLE public.store_settings ADD COLUMN IF NOT EXISTS bank_account_title TEXT NOT NULL DEFAULT 'Arshad Collection';
ALTER TABLE public.store_settings ADD COLUMN IF NOT EXISTS bank_account_number TEXT NOT NULL DEFAULT '';
ALTER TABLE public.store_settings ADD COLUMN IF NOT EXISTS bank_iban TEXT NOT NULL DEFAULT '';
ALTER TABLE public.store_settings ADD COLUMN IF NOT EXISTS jazzcash_number TEXT NOT NULL DEFAULT '0341-3399629';
ALTER TABLE public.store_settings ADD COLUMN IF NOT EXISTS jazzcash_account_title TEXT NOT NULL DEFAULT 'Arshad Collection';
ALTER TABLE public.store_settings ADD COLUMN IF NOT EXISTS easypaisa_number TEXT NOT NULL DEFAULT '0341-3399629';
ALTER TABLE public.store_settings ADD COLUMN IF NOT EXISTS easypaisa_account_title TEXT NOT NULL DEFAULT 'Arshad Collection';
ALTER TABLE public.store_settings ADD COLUMN IF NOT EXISTS payment_instructions TEXT NOT NULL DEFAULT 'WhatsApp payment screenshot for instant verification.';
ALTER TABLE public.store_settings ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW();

INSERT INTO public.store_settings (id) VALUES (1) ON CONFLICT (id) DO NOTHING;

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

ALTER TABLE public.orders ADD COLUMN IF NOT EXISTS user_id TEXT NOT NULL DEFAULT 'guest_user';
ALTER TABLE public.orders ADD COLUMN IF NOT EXISTS area TEXT NOT NULL DEFAULT '';
ALTER TABLE public.orders ADD COLUMN IF NOT EXISTS postal_code TEXT NOT NULL DEFAULT '';
ALTER TABLE public.orders ADD COLUMN IF NOT EXISTS delivery_instructions TEXT NOT NULL DEFAULT '';
ALTER TABLE public.orders ADD COLUMN IF NOT EXISTS items_json JSONB NOT NULL DEFAULT '[]'::jsonb;
ALTER TABLE public.orders ADD COLUMN IF NOT EXISTS tracking_url TEXT NOT NULL DEFAULT '';
ALTER TABLE public.orders ADD COLUMN IF NOT EXISTS courier TEXT NOT NULL DEFAULT '';
ALTER TABLE public.orders ADD COLUMN IF NOT EXISTS tracking_number TEXT NOT NULL DEFAULT '';
ALTER TABLE public.orders ADD COLUMN IF NOT EXISTS order_source TEXT NOT NULL DEFAULT 'Android App';
ALTER TABLE public.orders ADD COLUMN IF NOT EXISTS subtotal DOUBLE PRECISION NOT NULL DEFAULT 0;
ALTER TABLE public.orders ADD COLUMN IF NOT EXISTS discount DOUBLE PRECISION NOT NULL DEFAULT 0;
ALTER TABLE public.orders ADD COLUMN IF NOT EXISTS delivery_fee DOUBLE PRECISION NOT NULL DEFAULT 200;
ALTER TABLE public.orders ADD COLUMN IF NOT EXISTS coupon_code TEXT NOT NULL DEFAULT '';
ALTER TABLE public.orders ADD COLUMN IF NOT EXISTS payment_method TEXT NOT NULL DEFAULT 'Cash on Delivery';
ALTER TABLE public.orders ADD COLUMN IF NOT EXISTS payment_status TEXT NOT NULL DEFAULT 'Pending';
ALTER TABLE public.orders ADD COLUMN IF NOT EXISTS current_location TEXT NOT NULL DEFAULT '';
ALTER TABLE public.orders ADD COLUMN IF NOT EXISTS next_destination TEXT NOT NULL DEFAULT '';
ALTER TABLE public.orders ADD COLUMN IF NOT EXISTS location_details TEXT NOT NULL DEFAULT '';
ALTER TABLE public.orders ADD COLUMN IF NOT EXISTS shipment_notes TEXT NOT NULL DEFAULT '';
ALTER TABLE public.orders ADD COLUMN IF NOT EXISTS estimated_delivery_date TEXT NOT NULL DEFAULT '';
ALTER TABLE public.orders ADD COLUMN IF NOT EXISTS shipment_history_json JSONB NOT NULL DEFAULT '[]'::jsonb;
ALTER TABLE public.orders ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW();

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
  order_number TEXT NOT NULL,
  customer_name TEXT NOT NULL DEFAULT '',
  customer_phone TEXT NOT NULL DEFAULT '',
  customer_email TEXT NOT NULL DEFAULT '',
  request_type TEXT NOT NULL DEFAULT 'EXCHANGE',
  reason TEXT NOT NULL DEFAULT '',
  details TEXT NOT NULL DEFAULT '',
  status TEXT NOT NULL DEFAULT 'PENDING',
  admin_notes TEXT NOT NULL DEFAULT '',
  created_at_ms BIGINT NOT NULL DEFAULT 0,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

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

CREATE TABLE IF NOT EXISTS public.user_roles (
  user_id UUID PRIMARY KEY,
  role TEXT NOT NULL DEFAULT 'customer',
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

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

CREATE OR REPLACE FUNCTION public.touch_updated_at()
RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
  NEW.updated_at = NOW();
  RETURN NEW;
END;
$$;

DO $$
DECLARE tbl TEXT;
BEGIN
  FOREACH tbl IN ARRAY ARRAY[
    'products', 'categories', 'banners', 'flash_sales', 'coupons', 'store_settings',
    'orders', 'return_exchange_requests', 'account_deletion_requests', 'product_reviews', 'customer_profiles', 'device_tokens'
  ] LOOP
    EXECUTE format('DROP TRIGGER IF EXISTS trg_touch_%I ON public.%I;', tbl, tbl);
    EXECUTE format('CREATE TRIGGER trg_touch_%I BEFORE UPDATE ON public.%I FOR EACH ROW EXECUTE FUNCTION public.touch_updated_at();', tbl, tbl);
  END LOOP;
END $$;

GRANT USAGE ON SCHEMA public TO anon, authenticated, service_role;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO anon, authenticated, service_role;

DO $$
DECLARE tbl TEXT;
DECLARE pol RECORD;
BEGIN
  FOREACH tbl IN ARRAY ARRAY[
    'products', 'categories', 'banners', 'flash_sales', 'coupons', 'store_settings',
    'orders', 'order_items', 'notifications', 'return_exchange_requests',
    'account_deletion_requests', 'product_reviews', 'customer_profiles', 'device_tokens'
  ] LOOP
    EXECUTE format('ALTER TABLE public.%I REPLICA IDENTITY FULL;', tbl);
    EXECUTE format('ALTER TABLE public.%I ENABLE ROW LEVEL SECURITY;', tbl);
  END LOOP;
  FOREACH tbl IN ARRAY ARRAY[
    'banners', 'flash_sales', 'coupons', 'store_settings',
    'orders', 'order_items', 'notifications', 'return_exchange_requests',
    'account_deletion_requests', 'product_reviews', 'customer_profiles', 'device_tokens'
  ] LOOP
    FOR pol IN SELECT policyname FROM pg_policies WHERE schemaname = 'public' AND tablename = tbl LOOP
      EXECUTE format('DROP POLICY IF EXISTS %I ON public.%I;', pol.policyname, tbl);
    END LOOP;
  END LOOP;
END $$;

DO $$
DECLARE tbl TEXT;
BEGIN
  FOREACH tbl IN ARRAY ARRAY['products', 'categories'] LOOP
    EXECUTE format('GRANT SELECT ON TABLE public.%I TO anon, authenticated, service_role;', tbl);
    EXECUTE format('GRANT INSERT, UPDATE, DELETE ON TABLE public.%I TO authenticated, service_role;', tbl);
    IF NOT EXISTS (
      SELECT 1 FROM pg_policies WHERE schemaname = 'public' AND tablename = tbl AND policyname = format('Arshad public read %s', tbl)
    ) THEN
      EXECUTE format('CREATE POLICY "Arshad public read %I" ON public.%I FOR SELECT TO anon, authenticated USING (TRUE);', tbl, tbl);
    END IF;
    IF NOT EXISTS (
      SELECT 1 FROM pg_policies WHERE schemaname = 'public' AND tablename = tbl AND policyname = format('Arshad admin insert %s', tbl)
    ) THEN
      EXECUTE format('CREATE POLICY "Arshad admin insert %I" ON public.%I FOR INSERT TO authenticated WITH CHECK (public.is_arshad_admin());', tbl, tbl);
    END IF;
    IF NOT EXISTS (
      SELECT 1 FROM pg_policies WHERE schemaname = 'public' AND tablename = tbl AND policyname = format('Arshad admin update %s', tbl)
    ) THEN
      EXECUTE format('CREATE POLICY "Arshad admin update %I" ON public.%I FOR UPDATE TO authenticated USING (public.is_arshad_admin()) WITH CHECK (public.is_arshad_admin());', tbl, tbl);
    END IF;
    IF NOT EXISTS (
      SELECT 1 FROM pg_policies WHERE schemaname = 'public' AND tablename = tbl AND policyname = format('Arshad admin delete %s', tbl)
    ) THEN
      EXECUTE format('CREATE POLICY "Arshad admin delete %I" ON public.%I FOR DELETE TO authenticated USING (public.is_arshad_admin());', tbl, tbl);
    END IF;
  END LOOP;
END $$;

DO $$
DECLARE tbl TEXT;
BEGIN
  FOREACH tbl IN ARRAY ARRAY[
    'banners', 'flash_sales', 'coupons', 'store_settings', 'notifications'
  ] LOOP
    EXECUTE format('GRANT SELECT ON TABLE public.%I TO anon, authenticated, service_role;', tbl);
    EXECUTE format('GRANT INSERT, UPDATE, DELETE ON TABLE public.%I TO authenticated, service_role;', tbl);
    EXECUTE format('CREATE POLICY "Public read %I" ON public.%I FOR SELECT TO anon, authenticated USING (TRUE);', tbl, tbl);
    EXECUTE format('CREATE POLICY "Admin insert %I" ON public.%I FOR INSERT TO authenticated WITH CHECK (public.is_arshad_admin());', tbl, tbl);
    EXECUTE format('CREATE POLICY "Admin update %I" ON public.%I FOR UPDATE TO authenticated USING (public.is_arshad_admin()) WITH CHECK (public.is_arshad_admin());', tbl, tbl);
    EXECUTE format('CREATE POLICY "Admin delete %I" ON public.%I FOR DELETE TO authenticated USING (public.is_arshad_admin());', tbl, tbl);
  END LOOP;
END $$;

DO $$
DECLARE tbl TEXT;
BEGIN
  IF EXISTS (
    SELECT 1 FROM pg_publication
    WHERE pubname = 'supabase_realtime' AND puballtables = FALSE
  ) THEN
    FOREACH tbl IN ARRAY ARRAY[
      'products', 'categories', 'banners', 'flash_sales', 'coupons', 'store_settings',
      'orders', 'order_items', 'notifications', 'return_exchange_requests',
      'account_deletion_requests', 'product_reviews', 'customer_profiles'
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
  """.trimIndent()
}
