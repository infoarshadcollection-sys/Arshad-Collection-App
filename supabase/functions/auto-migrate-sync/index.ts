// Supabase Edge Function: auto-migrate-sync
// Server-side Automatic Database Migration, RLS Repair, Flash Sale Status Sync & Admin Mutation Proxy.
// Security: SUPABASE_SERVICE_ROLE_KEY and SUPABASE_DB_URL stay strictly server-side (Deno.env) and are NEVER returned to clients.
// Deploy via: supabase functions deploy auto-migrate-sync --no-verify-jwt

import { createClient } from "https://esm.sh/@supabase/supabase-js@2";
import { Client as PostgresClient } from "https://deno.land/x/postgres@v0.19.3/mod.ts";

const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type, x-arshad-admin-email, x-deploy-secret",
};

const CORE_TABLES = [
  "products",
  "categories",
  "banners",
  "flash_sales",
  "coupons",
  "store_settings",
  "orders",
  "order_items",
  "notifications",
  "return_exchange_requests",
  "account_deletion_requests",
  "product_reviews",
  "customer_profiles",
  "device_tokens",
  "couriers",
  "cart_items",
  "wishlist_items",
  "saved_addresses",
  "product_alerts",
  "spin_settings",
  "spin_prizes",
  "spin_attempts",
  "spin_coupons",
];

const REQUIRED_COLUMNS: Record<string, string[]> = {
  products: ["id", "name", "slug", "category_id", "price", "stock", "images", "is_active"],
  categories: ["id", "name", "slug", "image_url", "sort_order", "is_active"],
  banners: ["id", "title", "subtitle", "button_text", "target_category", "link_url", "image_url", "sort_order", "is_active"],
  flash_sales: ["id", "title", "start_time_ms", "end_time_ms", "is_manually_active", "status", "items_json"],
  coupons: ["code", "discount_type", "discount_value", "expiry_date", "usage_limit", "is_active"],
  store_settings: ["id", "default_delivery_fee", "free_delivery_threshold", "is_free_delivery_enabled"],
  orders: ["order_number", "customer_name", "total", "status", "payment_method", "payment_status", "order_source", "items_json"],
  order_items: ["order_id", "product_id", "product_name", "quantity", "unit_price"],
  notifications: ["id", "dedup_key", "title", "message", "type"],
  return_exchange_requests: ["id", "order_number", "customer_name", "request_type", "status"],
  account_deletion_requests: ["id", "user_id", "user_email", "username", "status"],
  product_reviews: ["id", "product_id", "customer_name", "rating", "review_text", "is_approved"],
  customer_profiles: ["uid", "email", "full_name", "phone", "city", "total_orders", "total_spend"],
  device_tokens: ["device_id", "fcm_token", "notifications_enabled", "platform"],
  couriers: ["code", "name", "tracking_url_template", "is_active"],
  cart_items: ["id", "user_id", "product_id", "quantity"],
  wishlist_items: ["id", "user_id", "product_id"],
  saved_addresses: ["user_uid", "full_name", "phone", "address", "city"],
  product_alerts: ["id", "user_uid", "product_id", "alert_type", "is_active"],
  spin_settings: ["id", "enabled", "show_on_homepage", "cooldown_hours"],
  spin_prizes: ["id", "label", "result_kind", "weight", "is_active"],
  spin_attempts: ["id", "user_id", "result_kind", "label"],
  spin_coupons: ["code", "user_id", "kind", "expires_at", "is_used"],
};

const IDEMPOTENT_MIGRATION_SQL = `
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

DO $$
BEGIN
  IF EXISTS (
    SELECT 1 FROM information_schema.columns
    WHERE table_schema = 'public' AND table_name = 'banners' AND column_name = 'cta_text'
  ) THEN
    EXECUTE $sql$
      UPDATE public.banners
      SET button_text = COALESCE(NULLIF(trim(cta_text), ''), button_text)
      WHERE COALESCE(trim(button_text), '') IN ('', 'Shop Now') AND COALESCE(trim(cta_text), '') <> '';
    $sql$;
  END IF;
  UPDATE public.banners
  SET target_category = COALESCE(NULLIF(trim(link_url), ''), target_category)
  WHERE COALESCE(trim(target_category), '') IN ('', 'men') AND COALESCE(trim(link_url), '') <> '';
EXCEPTION
  WHEN OTHERS THEN NULL;
END $$;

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
ALTER TABLE public.coupons ADD COLUMN IF NOT EXISTS expires_at TIMESTAMPTZ;
ALTER TABLE public.coupons ADD COLUMN IF NOT EXISTS usage_limit INTEGER NOT NULL DEFAULT 100;
ALTER TABLE public.coupons ADD COLUMN IF NOT EXISTS used_count INTEGER NOT NULL DEFAULT 0;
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

ALTER TABLE public.order_items ADD COLUMN IF NOT EXISTS order_number TEXT NOT NULL DEFAULT '';
ALTER TABLE public.order_items ADD COLUMN IF NOT EXISTS sku TEXT NOT NULL DEFAULT '';
ALTER TABLE public.order_items ADD COLUMN IF NOT EXISTS size TEXT NOT NULL DEFAULT '';
ALTER TABLE public.order_items ADD COLUMN IF NOT EXISTS color TEXT NOT NULL DEFAULT '';
ALTER TABLE public.order_items ADD COLUMN IF NOT EXISTS image_res_name TEXT NOT NULL DEFAULT '';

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

ALTER TABLE public.notifications ADD COLUMN IF NOT EXISTS dedup_key TEXT NOT NULL DEFAULT '';
ALTER TABLE public.notifications ADD COLUMN IF NOT EXISTS message TEXT NOT NULL DEFAULT '';
ALTER TABLE public.notifications ADD COLUMN IF NOT EXISTS body TEXT NOT NULL DEFAULT '';
ALTER TABLE public.notifications ADD COLUMN IF NOT EXISTS type TEXT NOT NULL DEFAULT 'ANNOUNCEMENT';
ALTER TABLE public.notifications ADD COLUMN IF NOT EXISTS image_url TEXT NOT NULL DEFAULT '';
ALTER TABLE public.notifications ADD COLUMN IF NOT EXISTS action_link TEXT NOT NULL DEFAULT '';
ALTER TABLE public.notifications ADD COLUMN IF NOT EXISTS product_id BIGINT NOT NULL DEFAULT 0;
ALTER TABLE public.notifications ADD COLUMN IF NOT EXISTS product_supabase_id TEXT NOT NULL DEFAULT '';
ALTER TABLE public.notifications ADD COLUMN IF NOT EXISTS order_number TEXT NOT NULL DEFAULT '';
ALTER TABLE public.notifications ADD COLUMN IF NOT EXISTS target_audience TEXT NOT NULL DEFAULT 'all_customers';
ALTER TABLE public.notifications ADD COLUMN IF NOT EXISTS sender_device_id TEXT NOT NULL DEFAULT '';
ALTER TABLE public.notifications ADD COLUMN IF NOT EXISTS delivery_status TEXT NOT NULL DEFAULT 'SENT';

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

ALTER TABLE public.device_tokens ADD COLUMN IF NOT EXISTS fcm_token TEXT NOT NULL DEFAULT '';
ALTER TABLE public.device_tokens ADD COLUMN IF NOT EXISTS user_uid TEXT NOT NULL DEFAULT 'guest_user';
ALTER TABLE public.device_tokens ADD COLUMN IF NOT EXISTS is_guest BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE public.device_tokens ADD COLUMN IF NOT EXISTS role TEXT NOT NULL DEFAULT 'guest';
ALTER TABLE public.device_tokens ADD COLUMN IF NOT EXISTS notifications_enabled BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE public.device_tokens ADD COLUMN IF NOT EXISTS platform TEXT NOT NULL DEFAULT 'android';
ALTER TABLE public.device_tokens ADD COLUMN IF NOT EXISTS app_version TEXT NOT NULL DEFAULT '8.0';
ALTER TABLE public.device_tokens ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW();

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

CREATE OR REPLACE FUNCTION public.get_registered_device_count()
RETURNS INTEGER
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
  SELECT COUNT(*)::INTEGER
  FROM public.device_tokens
  WHERE notifications_enabled = TRUE AND COALESCE(fcm_token, '') <> '';
$$;

GRANT EXECUTE ON FUNCTION public.get_registered_device_count() TO anon, authenticated, service_role;

CREATE INDEX IF NOT EXISTS idx_products_category_active ON public.products (category_id, is_active);
CREATE INDEX IF NOT EXISTS idx_flash_sales_window ON public.flash_sales (is_manually_active, start_time_ms, end_time_ms);
CREATE INDEX IF NOT EXISTS idx_orders_created_at ON public.orders (created_at DESC);
CREATE INDEX IF NOT EXISTS idx_orders_email ON public.orders (customer_email);
CREATE INDEX IF NOT EXISTS idx_orders_phone ON public.orders (customer_phone);
CREATE INDEX IF NOT EXISTS idx_order_items_order_id ON public.order_items (order_id);
CREATE INDEX IF NOT EXISTS idx_returns_order ON public.return_exchange_requests (order_number);
CREATE INDEX IF NOT EXISTS idx_reviews_product ON public.product_reviews (product_id, is_approved);
CREATE INDEX IF NOT EXISTS idx_notifications_created ON public.notifications (created_at DESC);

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
  -- Preserve ALL existing Website RLS policies on products and categories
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

GRANT SELECT, INSERT ON TABLE public.orders TO anon, authenticated, service_role;
GRANT UPDATE, DELETE ON TABLE public.orders TO authenticated, service_role;
CREATE POLICY "Read own or admin orders" ON public.orders
  FOR SELECT TO anon, authenticated
  USING (
    public.is_arshad_admin()
    OR (auth.uid() IS NOT NULL AND (
      user_id = auth.uid()::TEXT
      OR LOWER(customer_email) = LOWER(COALESCE(auth.jwt() ->> 'email', ''))
    ))
  );
CREATE POLICY "Create customer orders" ON public.orders
  FOR INSERT TO anon, authenticated
  WITH CHECK (length(trim(order_number)) > 0);
CREATE POLICY "Admin update orders" ON public.orders
  FOR UPDATE TO authenticated
  USING (public.is_arshad_admin())
  WITH CHECK (public.is_arshad_admin());
CREATE POLICY "Admin delete orders" ON public.orders
  FOR DELETE TO authenticated
  USING (public.is_arshad_admin());

GRANT SELECT, INSERT ON TABLE public.order_items TO anon, authenticated, service_role;
GRANT UPDATE, DELETE ON TABLE public.order_items TO authenticated, service_role;
CREATE POLICY "Read own or admin order_items" ON public.order_items
  FOR SELECT TO anon, authenticated
  USING (
    public.is_arshad_admin()
    OR EXISTS (
      SELECT 1 FROM public.orders o
      WHERE (o.id::TEXT = order_items.order_id::TEXT OR (o.order_number <> '' AND o.order_number = order_items.order_number)) AND (
        auth.uid() IS NOT NULL AND (
          o.user_id = auth.uid()::TEXT
          OR LOWER(o.customer_email) = LOWER(COALESCE(auth.jwt() ->> 'email', ''))
        )
      )
    )
  );
CREATE POLICY "Create customer order_items" ON public.order_items
  FOR INSERT TO anon, authenticated
  WITH CHECK (length(trim(product_name)) > 0 AND quantity > 0);
CREATE POLICY "Admin update order_items" ON public.order_items
  FOR UPDATE TO authenticated
  USING (public.is_arshad_admin())
  WITH CHECK (public.is_arshad_admin());
CREATE POLICY "Admin delete order_items" ON public.order_items
  FOR DELETE TO authenticated
  USING (public.is_arshad_admin());

GRANT SELECT, INSERT ON TABLE public.return_exchange_requests TO anon, authenticated, service_role;
GRANT UPDATE, DELETE ON TABLE public.return_exchange_requests TO authenticated, service_role;
CREATE POLICY "Read own or admin returns" ON public.return_exchange_requests
  FOR SELECT TO anon, authenticated
  USING (
    public.is_arshad_admin()
    OR (auth.uid() IS NOT NULL AND LOWER(customer_email) = LOWER(COALESCE(auth.jwt() ->> 'email', '')))
  );
CREATE POLICY "Submit return request" ON public.return_exchange_requests
  FOR INSERT TO anon, authenticated
  WITH CHECK (length(trim(order_number)) > 0);
CREATE POLICY "Admin update returns" ON public.return_exchange_requests
  FOR UPDATE TO authenticated
  USING (public.is_arshad_admin())
  WITH CHECK (public.is_arshad_admin());
CREATE POLICY "Admin delete returns" ON public.return_exchange_requests
  FOR DELETE TO authenticated
  USING (public.is_arshad_admin());

GRANT SELECT, INSERT ON TABLE public.account_deletion_requests TO anon, authenticated, service_role;
GRANT UPDATE, DELETE ON TABLE public.account_deletion_requests TO authenticated, service_role;
CREATE POLICY "Read own or admin deletion requests" ON public.account_deletion_requests
  FOR SELECT TO anon, authenticated
  USING (
    public.is_arshad_admin()
    OR (auth.uid() IS NOT NULL AND (
      user_id = auth.uid()::TEXT
      OR LOWER(user_email) = LOWER(COALESCE(auth.jwt() ->> 'email', ''))
    ))
  );
CREATE POLICY "Submit deletion request" ON public.account_deletion_requests
  FOR INSERT TO anon, authenticated
  WITH CHECK (length(trim(user_email)) > 0 OR length(trim(user_id)) > 0);
CREATE POLICY "Admin update deletion requests" ON public.account_deletion_requests
  FOR UPDATE TO authenticated
  USING (public.is_arshad_admin())
  WITH CHECK (public.is_arshad_admin());
CREATE POLICY "Admin delete deletion requests" ON public.account_deletion_requests
  FOR DELETE TO authenticated
  USING (public.is_arshad_admin());

GRANT SELECT, INSERT ON TABLE public.product_reviews TO anon, authenticated, service_role;
GRANT UPDATE, DELETE ON TABLE public.product_reviews TO authenticated, service_role;
CREATE POLICY "Public read approved reviews" ON public.product_reviews
  FOR SELECT TO anon, authenticated
  USING (is_approved = TRUE OR public.is_arshad_admin());
CREATE POLICY "Submit product review" ON public.product_reviews
  FOR INSERT TO anon, authenticated
  WITH CHECK (rating >= 1 AND rating <= 5 AND length(trim(review_text)) > 0);
CREATE POLICY "Admin update reviews" ON public.product_reviews
  FOR UPDATE TO authenticated
  USING (public.is_arshad_admin())
  WITH CHECK (public.is_arshad_admin());
CREATE POLICY "Admin delete reviews" ON public.product_reviews
  FOR DELETE TO authenticated
  USING (public.is_arshad_admin());

GRANT SELECT, INSERT, UPDATE ON TABLE public.customer_profiles TO anon, authenticated, service_role;
GRANT DELETE ON TABLE public.customer_profiles TO authenticated, service_role;
CREATE POLICY "Read own or admin profiles" ON public.customer_profiles
  FOR SELECT TO anon, authenticated
  USING (
    public.is_arshad_admin()
    OR (auth.uid() IS NOT NULL AND (
      uid = auth.uid()::TEXT
      OR LOWER(email) = LOWER(COALESCE(auth.jwt() ->> 'email', ''))
    ))
  );
CREATE POLICY "Upsert customer profile insert" ON public.customer_profiles
  FOR INSERT TO anon, authenticated
  WITH CHECK (length(trim(uid)) > 0);
CREATE POLICY "Update own or admin profile" ON public.customer_profiles
  FOR UPDATE TO anon, authenticated
  USING (
    public.is_arshad_admin()
    OR (auth.uid() IS NOT NULL AND (
      uid = auth.uid()::TEXT
      OR LOWER(email) = LOWER(COALESCE(auth.jwt() ->> 'email', ''))
    ))
  )
  WITH CHECK (
    public.is_arshad_admin()
    OR (auth.uid() IS NOT NULL AND (
      uid = auth.uid()::TEXT
      OR LOWER(email) = LOWER(COALESCE(auth.jwt() ->> 'email', ''))
    ))
  );
CREATE POLICY "Admin delete profiles" ON public.customer_profiles
  FOR DELETE TO authenticated
  USING (public.is_arshad_admin());

GRANT INSERT, UPDATE ON TABLE public.device_tokens TO anon, authenticated, service_role;
GRANT SELECT, DELETE ON TABLE public.device_tokens TO authenticated, service_role;
CREATE POLICY "Admin read device_tokens" ON public.device_tokens
  FOR SELECT TO authenticated
  USING (public.is_arshad_admin());
CREATE POLICY "Device register insert" ON public.device_tokens
  FOR INSERT TO anon, authenticated
  WITH CHECK (length(trim(device_id)) > 0);
CREATE POLICY "Device register update" ON public.device_tokens
  FOR UPDATE TO anon, authenticated
  USING (length(trim(device_id)) > 0)
  WITH CHECK (length(trim(device_id)) > 0);
CREATE POLICY "Admin delete device_tokens" ON public.device_tokens
  FOR DELETE TO authenticated
  USING (public.is_arshad_admin());

DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_schema = 'storage' AND table_name = 'buckets') THEN
    INSERT INTO storage.buckets (id, name, public)
    VALUES ('products', 'products', TRUE), ('product-images', 'product-images', TRUE)
    ON CONFLICT (id) DO UPDATE SET public = TRUE;
  END IF;
  IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_schema = 'storage' AND table_name = 'objects') THEN
    DROP POLICY IF EXISTS "Public read product images" ON storage.objects;
    CREATE POLICY "Public read product images" ON storage.objects
      FOR SELECT TO anon, authenticated
      USING (bucket_id IN ('products', 'product-images'));
    DROP POLICY IF EXISTS "Admin upload product images" ON storage.objects;
    CREATE POLICY "Admin upload product images" ON storage.objects
      FOR INSERT TO authenticated
      WITH CHECK (bucket_id IN ('products', 'product-images') AND public.is_arshad_admin());
    DROP POLICY IF EXISTS "Admin update product images" ON storage.objects;
    CREATE POLICY "Admin update product images" ON storage.objects
      FOR UPDATE TO authenticated
      USING (bucket_id IN ('products', 'product-images') AND public.is_arshad_admin());
    DROP POLICY IF EXISTS "Admin delete product images" ON storage.objects;
    CREATE POLICY "Admin delete product images" ON storage.objects
      FOR DELETE TO authenticated
      USING (bucket_id IN ('products', 'product-images') AND public.is_arshad_admin());
  END IF;
EXCEPTION
  WHEN insufficient_privilege THEN NULL;
END $$;

CREATE OR REPLACE FUNCTION public.refresh_flash_sale_statuses()
RETURNS INTEGER
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
  now_ms BIGINT := (EXTRACT(EPOCH FROM NOW()) * 1000)::BIGINT;
  updated_count INTEGER := 0;
BEGIN
  UPDATE public.flash_sales
  SET status = CASE
      WHEN is_manually_active = FALSE THEN 'paused'
      WHEN now_ms < start_time_ms THEN 'upcoming'
      WHEN end_time_ms > 0 AND now_ms >= end_time_ms THEN 'expired'
      ELSE 'active'
    END,
    updated_at_ms = now_ms
  WHERE status IS DISTINCT FROM (
    CASE
      WHEN is_manually_active = FALSE THEN 'paused'
      WHEN now_ms < start_time_ms THEN 'upcoming'
      WHEN end_time_ms > 0 AND now_ms >= end_time_ms THEN 'expired'
      ELSE 'active'
    END
  );
  GET DIAGNOSTICS updated_count = ROW_COUNT;
  RETURN updated_count;
END;
$$;

GRANT EXECUTE ON FUNCTION public.refresh_flash_sale_statuses() TO anon, authenticated, service_role;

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

CREATE TABLE IF NOT EXISTS public.cart_items (
  id TEXT PRIMARY KEY DEFAULT gen_random_uuid()::TEXT,
  user_id TEXT NOT NULL,
  product_id TEXT NOT NULL DEFAULT '',
  product_numeric_id BIGINT NOT NULL DEFAULT 0,
  selected_size TEXT NOT NULL DEFAULT '',
  selected_color TEXT NOT NULL DEFAULT '',
  quantity INTEGER NOT NULL DEFAULT 1,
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

CREATE TABLE IF NOT EXISTS public.spin_prizes (
  id INTEGER PRIMARY KEY,
  label TEXT NOT NULL,
  result_kind TEXT NOT NULL,
  discount_percent DOUBLE PRECISION NOT NULL DEFAULT 0,
  weight INTEGER NOT NULL DEFAULT 10,
  is_active BOOLEAN NOT NULL DEFAULT TRUE
);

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

NOTIFY pgrst, 'reload schema';
`;

const MUTABLE_ADMIN_TABLES = new Set([
  "products",
  "categories",
  "banners",
  "flash_sales",
  "coupons",
  "store_settings",
  "orders",
  "notifications",
  "product_reviews",
  "return_exchange_requests",
  "account_deletion_requests",
]);

function computeFlashSaleStatus(sale: {
  start_time_ms?: number;
  end_time_ms?: number;
  is_manually_active?: boolean;
}, nowMs: number): string {
  if (sale.is_manually_active === false) return "paused";
  const start = Number(sale.start_time_ms ?? 0);
  const end = Number(sale.end_time_ms ?? 0);
  if (nowMs < start) return "upcoming";
  if (end > 0 && nowMs >= end) return "expired";
  return "active";
}

async function syncFlashSaleStatuses(supabaseAdmin: ReturnType<typeof createClient>) {
  const nowMs = Date.now();
  const summary = { checked: 0, updated: 0, active: 0, upcoming: 0, expired: 0, paused: 0 };

  const { data: sales, error } = await supabaseAdmin
    .from("flash_sales")
    .select("id, start_time_ms, end_time_ms, is_manually_active, status");

  if (error || !sales) {
    return { ...summary, error: error?.message ?? null };
  }

  summary.checked = sales.length;
  for (const row of sales) {
    const computed = computeFlashSaleStatus(row, nowMs);
    if (computed === "active") summary.active++;
    else if (computed === "upcoming") summary.upcoming++;
    else if (computed === "expired") summary.expired++;
    else summary.paused++;

    if (row.status !== computed) {
      const { error: updErr } = await supabaseAdmin
        .from("flash_sales")
        .update({ status: computed, updated_at_ms: nowMs })
        .eq("id", row.id);
      if (!updErr) summary.updated++;
    }
  }
  return summary;
}

function constantTimeEqual(a: string, b: string): boolean {
  if (!a || !b || a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) {
    diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  }
  return diff === 0;
}

type AuthOutcome = {
  authorized: boolean;
  method: "deploy_secret" | "service_role" | "admin_jwt" | "none";
  email: string;
  statusCode: 200 | 401 | 403;
  error: string;
};

async function verifyAdminAuth(
  req: Request,
  supabaseAdmin: ReturnType<typeof createClient>,
  serviceRoleKey: string,
  allowDeploySecret: boolean,
): Promise<AuthOutcome> {
  const deploySecret = (Deno.env.get("AUTO_MIGRATE_DEPLOY_SECRET") ?? "").trim();
  const anonKey = (Deno.env.get("SUPABASE_ANON_KEY") ?? "").trim();
  const deployHeader = (req.headers.get("x-deploy-secret") ?? "").trim();
  const authHeader = req.headers.get("authorization") ?? "";
  const token = authHeader.replace(/^Bearer\s+/i, "").trim();

  if (allowDeploySecret && deploySecret && (constantTimeEqual(deployHeader, deploySecret) || constantTimeEqual(token, deploySecret))) {
    return { authorized: true, method: "deploy_secret", email: "ci-deployer", statusCode: 200, error: "" };
  }

  if (serviceRoleKey && constantTimeEqual(token, serviceRoleKey)) {
    return { authorized: true, method: "service_role", email: "service-role", statusCode: 200, error: "" };
  }

  if (!token || (anonKey && constantTimeEqual(token, anonKey)) || token.startsWith("sb_publishable_")) {
    return {
      authorized: false,
      method: "none",
      email: "",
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
      return {
        authorized: false,
        method: "none",
        email: "",
        statusCode: 401,
        error: "Unauthorized: invalid or expired authentication token.",
      };
    }
    const email = (data.user.email ?? "").toLowerCase();
    // Security: NEVER trust client-writable user_metadata.role or spoofable x-arshad-admin-email headers;
    // check server-managed app_metadata, admin allowlist, or user_roles table.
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
    const isAllowed = configuredAdmins.includes(email) || appRole === "admin" || dbRoleAdmin;
    if (!isAllowed) {
      return {
        authorized: false,
        method: "none",
        email,
        statusCode: 403,
        error: "Forbidden: administrator privileges required.",
      };
    }
    return { authorized: true, method: "admin_jwt", email, statusCode: 200, error: "" };
  } catch {
    return {
      authorized: false,
      method: "none",
      email: "",
      statusCode: 401,
      error: "Unauthorized: token verification failed.",
    };
  }
}

async function checkSchemaHealth(supabaseAdmin: ReturnType<typeof createClient>) {
  const missingTables: string[] = [];
  const verifiedTables: string[] = [];
  const missingColumns: Record<string, string[]> = {};

  for (const tbl of CORE_TABLES) {
    const { error } = await supabaseAdmin.from(tbl).select("*", { count: "exact", head: true });
    if (error && (error.code === "PGRST205" || error.message.includes("does not exist"))) {
      missingTables.push(tbl);
      continue;
    }
    verifiedTables.push(tbl);
    const reqCols = REQUIRED_COLUMNS[tbl] ?? [];
    if (reqCols.length > 0) {
      const { error: colErr } = await supabaseAdmin.from(tbl).select(reqCols.join(",")).limit(0);
      if (colErr) {
        const missingForTbl: string[] = [];
        for (const col of reqCols) {
          const { error: singleErr } = await supabaseAdmin.from(tbl).select(col).limit(0);
          if (singleErr) missingForTbl.push(col);
        }
        if (missingForTbl.length > 0) {
          missingColumns[tbl] = missingForTbl;
        }
      }
    }
  }
  return { missingTables, verifiedTables, missingColumns };
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") {
    return new Response("ok", { headers: corsHeaders });
  }

  try {
    const supabaseUrl = Deno.env.get("SUPABASE_URL") ?? "";
    const serviceRoleKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "";
    const dbUrl = Deno.env.get("SUPABASE_DB_URL") ?? "";

    if (!supabaseUrl || !serviceRoleKey) {
      return new Response(
        JSON.stringify({ ok: false, error: "Server-side Supabase credentials not configured." }),
        { status: 500, headers: { ...corsHeaders, "Content-Type": "application/json" } },
      );
    }

    const body = req.method === "POST" ? await req.json().catch(() => ({})) : {};
    const action = String(body.action ?? "auto_heal");
    const reason = String(body.reason ?? "scheduled_or_reactive");

    // Server-side admin client (SERVICE_ROLE_KEY stays strictly inside Edge Function runtime)
    const supabaseAdmin = createClient(supabaseUrl, serviceRoleKey);

    // Security check (verify_jwt = false): validate admin JWT or server deployment secret on EVERY action
    const allowDeploySecret = action !== "admin_mutate";
    const authCheck = await verifyAdminAuth(req, supabaseAdmin, serviceRoleKey, allowDeploySecret);
    if (!authCheck.authorized) {
      return new Response(
        JSON.stringify({ ok: false, error: authCheck.error }),
        { status: authCheck.statusCode, headers: { ...corsHeaders, "Content-Type": "application/json" } },
      );
    }

    if (action === "admin_mutate") {
      const table = String(body.table ?? "").trim();
      const operation = String(body.operation ?? "upsert").toLowerCase();
      if (!MUTABLE_ADMIN_TABLES.has(table)) {
        return new Response(
          JSON.stringify({ ok: false, error: `Table '${table}' is not permitted for admin_mutate.` }),
          { status: 400, headers: { ...corsHeaders, "Content-Type": "application/json" } },
        );
      }

      if (operation === "upsert") {
        const payload = body.payload;
        const onConflict = String(body.on_conflict ?? "id");
        if (!payload || typeof payload !== "object") {
          return new Response(
            JSON.stringify({ ok: false, error: "Missing payload for upsert." }),
            { status: 400, headers: { ...corsHeaders, "Content-Type": "application/json" } },
          );
        }
        const { data, error } = await supabaseAdmin
          .from(table)
          .upsert(payload, { onConflict })
          .select();

        if (error) {
          return new Response(
            JSON.stringify({ ok: false, error: error.message, code: error.code }),
            { status: 400, headers: { ...corsHeaders, "Content-Type": "application/json" } },
          );
        }
        return new Response(
          JSON.stringify({ ok: true, table, operation, data: data ?? [] }),
          { status: 200, headers: { ...corsHeaders, "Content-Type": "application/json" } },
        );
      } else if (operation === "patch") {
        const payload = body.payload;
        const matchCol = String(body.match_column ?? "id");
        const matchVal = String(body.match_value ?? "");
        if (!payload || typeof payload !== "object" || !matchVal) {
          return new Response(
            JSON.stringify({ ok: false, error: "Missing payload or match_value for patch." }),
            { status: 400, headers: { ...corsHeaders, "Content-Type": "application/json" } },
          );
        }
        const { data, error } = await supabaseAdmin
          .from(table)
          .update(payload)
          .eq(matchCol, matchVal)
          .select();

        if (error) {
          return new Response(
            JSON.stringify({ ok: false, error: error.message, code: error.code }),
            { status: 400, headers: { ...corsHeaders, "Content-Type": "application/json" } },
          );
        }
        return new Response(
          JSON.stringify({ ok: true, table, operation, data: data ?? [] }),
          { status: 200, headers: { ...corsHeaders, "Content-Type": "application/json" } },
        );
      } else if (operation === "delete") {
        const matchCol = String(body.match_column ?? "id");
        const matchVal = String(body.match_value ?? "");
        if (!matchVal) {
          return new Response(
            JSON.stringify({ ok: false, error: "Missing match_value for delete." }),
            { status: 400, headers: { ...corsHeaders, "Content-Type": "application/json" } },
          );
        }
        const { error } = await supabaseAdmin.from(table).delete().eq(matchCol, matchVal);
        if (error) {
          return new Response(
            JSON.stringify({ ok: false, error: error.message, code: error.code }),
            { status: 400, headers: { ...corsHeaders, "Content-Type": "application/json" } },
          );
        }
        return new Response(
          JSON.stringify({ ok: true, table, operation }),
          { status: 200, headers: { ...corsHeaders, "Content-Type": "application/json" } },
        );
      }

      return new Response(
        JSON.stringify({ ok: false, error: `Unsupported operation '${operation}'.` }),
        { status: 400, headers: { ...corsHeaders, "Content-Type": "application/json" } },
      );
    }

    if (action === "sync_flash_sale_statuses") {
      const flashSummary = await syncFlashSaleStatuses(supabaseAdmin);
      return new Response(
        JSON.stringify({ ok: true, action, flash_sales_synced: flashSummary }),
        { status: 200, headers: { ...corsHeaders, "Content-Type": "application/json" } },
      );
    }

    if (action === "verify") {
      const health = await checkSchemaHealth(supabaseAdmin);
      const flashSummary = await syncFlashSaleStatuses(supabaseAdmin);
      return new Response(
        JSON.stringify({
          ok: health.missingTables.length === 0 && Object.keys(health.missingColumns).length === 0,
          action,
          verified_tables: health.verifiedTables,
          missing_tables: health.missingTables,
          missing_columns: health.missingColumns,
          flash_sales_synced: flashSummary,
          checked_at_ms: Date.now(),
        }),
        { status: 200, headers: { ...corsHeaders, "Content-Type": "application/json" } },
      );
    }

    // Default action: auto_heal
    const actionsTaken: string[] = [];
    let migrated = false;
    let schemaReloaded = false;

    if (dbUrl) {
      const pg = new PostgresClient(dbUrl);
      try {
        await pg.connect();
        await pg.queryArray(IDEMPOTENT_MIGRATION_SQL);
        migrated = true;
        schemaReloaded = true;
        actionsTaken.push(`Applied full idempotent schema & role-scoped RLS migration (reason=${reason})`);
        actionsTaken.push("Reloaded PostgREST schema cache (NOTIFY pgrst)");
      } catch (pgErr) {
        const msg = pgErr instanceof Error ? pgErr.message : String(pgErr);
        actionsTaken.push(`Direct DDL execution notice (reason=${reason}): ${msg}`);
      } finally {
        try {
          await pg.end();
        } catch {
          // ignore close failure
        }
      }
    } else {
      actionsTaken.push("SUPABASE_DB_URL unavailable; skipped direct DDL and performed service-role verification");
    }

    const health = await checkSchemaHealth(supabaseAdmin);
    const flashSalesSynced = await syncFlashSaleStatuses(supabaseAdmin);
    if (flashSalesSynced.updated > 0) {
      actionsTaken.push(`Updated status for ${flashSalesSynced.updated} flash_sales rows`);
    }

    return new Response(
      JSON.stringify({
        ok: health.missingTables.length === 0 && Object.keys(health.missingColumns).length === 0,
        migrated,
        schema_reloaded: schemaReloaded,
        verified_tables: health.verifiedTables,
        missing_tables: health.missingTables,
        missing_columns: health.missingColumns,
        flash_sales_synced: flashSalesSynced,
        actions_taken: actionsTaken,
        checked_at_ms: Date.now(),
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
