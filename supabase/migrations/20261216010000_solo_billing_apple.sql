-- SOLO AI Pro on iPhone: App Store subscriptions (StoreKit 2) unlock the same Pro as Google Play
-- and Stripe. Adds 'apple' as a subscription source. For 'apple', external_id is the
-- subscription's originalTransactionId, which stays the same across renewals.
-- Nothing else changes: same table, same entitlement rules, same grants (CREATE OR REPLACE keeps
-- the existing EXECUTE grants). Run once in the Supabase SQL editor before deploying the matching
-- server (joshuawayzwright/solo-commerce, api/solo-billing.js apple_verify and ?asn=1).
BEGIN;

ALTER TABLE solo_private.billing_subscriptions
  DROP CONSTRAINT billing_subscriptions_source_check;
ALTER TABLE solo_private.billing_subscriptions
  ADD CONSTRAINT billing_subscriptions_source_check CHECK (source IN ('play', 'stripe', 'apple'));

CREATE OR REPLACE FUNCTION public.solo_billing_upsert(
  p_user_id uuid, p_source text, p_external_id text, p_product text, p_plan text, p_status text,
  p_expires_at timestamptz, p_auto_renew boolean, p_is_test boolean, p_replaces text DEFAULT NULL
) RETURNS jsonb
LANGUAGE plpgsql SECURITY INVOKER SET search_path = '' AS $$
DECLARE
  v_now timestamptz := clock_timestamp();
  v_owner uuid;
BEGIN
  IF p_user_id IS NULL OR p_source IS NULL OR p_source NOT IN ('play', 'stripe', 'apple')
    OR p_external_id IS NULL OR length(p_external_id) NOT BETWEEN 1 AND 2048
    OR p_product IS NULL OR length(p_product) NOT BETWEEN 1 AND 100
    OR length(p_plan) > 100 OR p_auto_renew IS NULL OR p_is_test IS NULL
    OR length(p_replaces) > 2048
    OR p_status IS NULL OR p_status NOT IN ('active', 'trialing', 'grace', 'canceled', 'past_due',
      'on_hold', 'paused', 'expired', 'pending', 'pending_canceled', 'ended', 'unpaid', 'incomplete',
      'incomplete_expired', 'revoked', 'refunded', 'replaced') THEN
    RETURN jsonb_build_object('ok', false, 'code', 'invalid_request');
  END IF;
  BEGIN
    INSERT INTO solo_private.billing_subscriptions AS b
      (user_id, source, external_id, product, plan, status, expires_at, auto_renew, is_test, created_at, updated_at)
    VALUES (p_user_id, p_source, p_external_id, p_product, p_plan, p_status, p_expires_at, p_auto_renew, p_is_test, v_now, v_now)
    ON CONFLICT (source, external_id) DO UPDATE
      SET product = excluded.product, plan = excluded.plan,
          status = CASE WHEN b.status = 'revoked' THEN 'revoked' ELSE excluded.status END,
          expires_at = excluded.expires_at, auto_renew = excluded.auto_renew,
          is_test = excluded.is_test, updated_at = excluded.updated_at
      WHERE b.user_id = excluded.user_id
    RETURNING b.user_id INTO v_owner;
  EXCEPTION WHEN foreign_key_violation THEN
    RETURN jsonb_build_object('ok', false, 'code', 'user_not_found');
  END;
  IF v_owner IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'code', 'owner_mismatch');
  END IF;
  IF p_replaces IS NOT NULL AND p_replaces <> p_external_id THEN
    UPDATE solo_private.billing_subscriptions
      SET status = 'replaced', auto_renew = false, updated_at = v_now
      WHERE source = p_source AND external_id = p_replaces AND user_id = p_user_id
        AND status NOT IN ('revoked', 'replaced');
  END IF;
  RETURN jsonb_build_object('ok', true, 'code', 'saved',
    'entitled', solo_private.billing_entitled(p_user_id, v_now));
END;
$$;

CREATE OR REPLACE FUNCTION public.solo_billing_revoke(p_source text, p_external_id text)
RETURNS jsonb
LANGUAGE plpgsql SECURITY INVOKER SET search_path = '' AS $$
BEGIN
  IF p_source IS NULL OR p_source NOT IN ('play', 'stripe', 'apple')
    OR p_external_id IS NULL OR length(p_external_id) NOT BETWEEN 1 AND 2048 THEN
    RETURN jsonb_build_object('ok', false, 'code', 'invalid_request');
  END IF;
  UPDATE solo_private.billing_subscriptions
    SET status = 'revoked', auto_renew = false, updated_at = clock_timestamp()
    WHERE source = p_source AND external_id = p_external_id;
  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', true, 'code', 'not_found');
  END IF;
  RETURN jsonb_build_object('ok', true, 'code', 'revoked');
END;
$$;

COMMIT;
