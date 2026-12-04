-- Non-destructive incremental security patch for existing Arshad Collection Supabase project.
-- Preserves all tables and data: does NOT drop or recreate any tables.

-- (2) Restrict stock deduction and coupon usage RPCs strictly to service_role
REVOKE ALL ON FUNCTION public.deduct_product_stock_safe(TEXT, INTEGER) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.deduct_product_stock_safe(TEXT, INTEGER) TO service_role;

REVOKE ALL ON FUNCTION public.decrement_coupon_usage(TEXT) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.decrement_coupon_usage(TEXT) TO service_role;

-- (3) Fix order_items SELECT policy to qualify order_items.order_number (and order_items.order_id)
DROP POLICY IF EXISTS "Read own or admin order_items" ON public.order_items;
CREATE POLICY "Read own or admin order_items" ON public.order_items
  FOR SELECT TO anon, authenticated
  USING (
    public.is_arshad_admin()
    OR EXISTS (
      SELECT 1 FROM public.orders o
      WHERE (
        o.id::TEXT = order_items.order_id::TEXT
        OR (o.order_number <> '' AND o.order_number = order_items.order_number)
      )
      AND auth.uid() IS NOT NULL
      AND (
        o.user_id = auth.uid()::TEXT
        OR LOWER(o.customer_email) = LOWER(COALESCE(auth.jwt() ->> 'email', ''))
      )
    )
  );

NOTIFY pgrst, 'reload schema';
