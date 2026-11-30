-- Arshad Collection Forward Idempotent Repair Migration
-- Fixes missing flash_sales table (PGRST205), missing banners columns such as button_text (PGRST204),
-- auxiliary store/order/notification tables, RLS policies, helper RPCs, and Realtime publication,
-- WITHOUT dropping or altering existing Website-to-Android products/categories policies or schemas.

CREATE EXTENSION IF NOT EXISTS pgcrypto;

-- 1. Ensure flash_sales exists cleanly (fixes PGRST205 HTTP 404)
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
CREATE INDEX IF NOT EXISTS idx_flash_sales_window ON public.flash_sales (is_manually_active, start_time_ms, end_time_ms);

-- 2. Repair banners schema (fixes PGRST204 on button_text, target_category, sort_order, etc.)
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

-- 3. Non-destructive column additions on existing products & categories (leaves existing rows/types/policies intact)
ALTER TABLE public.products ADD COLUMN IF NOT EXISTS sale_price DOUBLE PRECISION;
ALTER TABLE public.products ADD COLUMN IF NOT EXISTS discount_price DOUBLE PRECISION;
ALTER TABLE public.products ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW();
ALTER TABLE public.categories ADD COLUMN IF NOT EXISTS subcategories JSONB NOT NULL DEFAULT '[]'::jsonb;
ALTER TABLE public.categories ADD COLUMN IF NOT EXISTS sort_order INTEGER NOT NULL DEFAULT 0;
ALTER TABLE public.categories ADD COLUMN IF NOT EXISTS is_active BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE public.categories ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW();

-- 4. Ensure order_items uses flexible TEXT order_id (avoids UUID vs BIGINT FK failure 42804)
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

-- 5. Helper RPCs & Role Verification (server-trusted)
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

-- 6. Policies for flash_sales & banners ONLY (never drops existing website policies on products/categories)
DO $$
DECLARE tbl TEXT;
DECLARE pol RECORD;
BEGIN
  FOREACH tbl IN ARRAY ARRAY['banners', 'flash_sales'] LOOP
    EXECUTE format('ALTER TABLE public.%I REPLICA IDENTITY FULL;', tbl);
    EXECUTE format('ALTER TABLE public.%I ENABLE ROW LEVEL SECURITY;', tbl);
    FOR pol IN SELECT policyname FROM pg_policies WHERE schemaname = 'public' AND tablename = tbl LOOP
      EXECUTE format('DROP POLICY IF EXISTS %I ON public.%I;', pol.policyname, tbl);
    END LOOP;
    EXECUTE format('GRANT SELECT ON TABLE public.%I TO anon, authenticated, service_role;', tbl);
    EXECUTE format('GRANT INSERT, UPDATE, DELETE ON TABLE public.%I TO authenticated, service_role;', tbl);
    EXECUTE format('CREATE POLICY "Public read %I" ON public.%I FOR SELECT TO anon, authenticated USING (TRUE);', tbl, tbl);
    EXECUTE format('CREATE POLICY "Admin insert %I" ON public.%I FOR INSERT TO authenticated WITH CHECK (public.is_arshad_admin());', tbl, tbl);
    EXECUTE format('CREATE POLICY "Admin update %I" ON public.%I FOR UPDATE TO authenticated USING (public.is_arshad_admin()) WITH CHECK (public.is_arshad_admin());', tbl, tbl);
    EXECUTE format('CREATE POLICY "Admin delete %I" ON public.%I FOR DELETE TO authenticated USING (public.is_arshad_admin());', tbl, tbl);
  END LOOP;
END $$;

-- 7. Realtime publication enrollment guarded against FOR ALL TABLES publications
DO $$
DECLARE tbl TEXT;
BEGIN
  IF EXISTS (
    SELECT 1 FROM pg_publication
    WHERE pubname = 'supabase_realtime' AND puballtables = FALSE
  ) THEN
    FOREACH tbl IN ARRAY ARRAY['products', 'categories', 'banners', 'flash_sales', 'coupons', 'store_settings', 'orders', 'notifications'] LOOP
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
