-- SOLO AI Pro subscriptions (Google Play Billing in the Android app, Stripe on the website).
-- Both unlock the same Pro ('member' tier) on the same SOLO account.
-- The server verifies every purchase with Google or Stripe before calling these functions;
-- only the server (service_role) can reach any of it, and anon and authenticated have no
-- access. Deleting the SOLO account deletes its subscription records (ON DELETE CASCADE);
-- Google and Stripe keep their own payment records.
--
-- customer_tier keeps its order of checks: the session first, then a blocked chat_members
-- row still blocks, then an active manual membership or an active subscription gives
-- 'member'; everything else is unchanged. Applying this changes nothing for anyone until a
-- subscription row exists. Run once in the Supabase SQL editor before deploying the matching
-- server (joshuawayzwright/solo-commerce, api/solo-billing.js).
BEGIN;

CREATE TABLE solo_private.billing_subscriptions (
  user_id uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
  source text NOT NULL CHECK (source IN ('play', 'stripe')),
  -- Google Play purchase token, or Stripe subscription id (sub_...).
  external_id text NOT NULL CHECK (length(external_id) BETWEEN 1 AND 2048),
  product text NOT NULL CHECK (length(product) BETWEEN 1 AND 100),
  plan text CHECK (length(plan) <= 100),
  -- Entitling: active, trialing, grace, canceled (auto-renew off, paid time left), past_due.
  -- Not entitling: everything else. 'revoked' (refunded or voided by Google) is never undone
  -- by a later update; only the owner can change it by hand.
  status text NOT NULL CHECK (status IN ('active', 'trialing', 'grace', 'canceled', 'past_due',
    'on_hold', 'paused', 'expired', 'pending', 'pending_canceled', 'ended', 'unpaid', 'incomplete',
    'incomplete_expired', 'revoked', 'refunded', 'replaced')),
  expires_at timestamptz,
  auto_renew boolean NOT NULL DEFAULT false,
  is_test boolean NOT NULL DEFAULT false,
  created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
  updated_at timestamptz NOT NULL DEFAULT clock_timestamp(),
  PRIMARY KEY (source, external_id)
);
CREATE INDEX billing_subscriptions_user_idx ON solo_private.billing_subscriptions (user_id);

ALTER TABLE solo_private.billing_subscriptions ENABLE ROW LEVEL SECURITY;
ALTER TABLE solo_private.billing_subscriptions FORCE ROW LEVEL SECURITY;
REVOKE ALL ON solo_private.billing_subscriptions FROM PUBLIC, anon, authenticated, service_role;
GRANT SELECT ON solo_private.billing_subscriptions TO service_role;
GRANT INSERT (user_id, source, external_id, product, plan, status, expires_at, auto_renew, is_test, created_at, updated_at)
  ON solo_private.billing_subscriptions TO service_role;
GRANT UPDATE (product, plan, status, expires_at, auto_renew, is_test, updated_at)
  ON solo_private.billing_subscriptions TO service_role;

-- True when the account has a paid (or trial) subscription that is still running.
CREATE FUNCTION solo_private.billing_entitled(p_user_id uuid, p_now timestamptz)
RETURNS boolean
LANGUAGE sql STABLE SECURITY INVOKER SET search_path = '' AS $$
  SELECT EXISTS (
    SELECT 1 FROM solo_private.billing_subscriptions b
    WHERE b.user_id = p_user_id AND b.expires_at > p_now
      AND b.status IN ('active', 'trialing', 'grace', 'canceled', 'past_due')
  )
$$;

-- 'member' or 'free' when the account may chat; otherwise the denial code.
-- Same as 20261114010000_solo_open_access.sql, plus: an active subscription gives 'member'.
CREATE OR REPLACE FUNCTION solo_private.customer_tier(
  p_user_id uuid, p_session_id uuid, p_now timestamptz, p_open_access boolean
) RETURNS text
LANGUAGE plpgsql SECURITY INVOKER SET search_path = '' AS $$
DECLARE
  v_member solo_private.chat_members%ROWTYPE;
  v_has_member boolean;
BEGIN
  IF p_user_id IS NULL OR p_session_id IS NULL OR p_now IS NULL THEN
    RETURN 'invalid_request';
  END IF;
  IF NOT EXISTS (
    SELECT 1 FROM auth.sessions s
    WHERE s.id = p_session_id AND s.user_id = p_user_id
      AND (s.not_after IS NULL OR s.not_after > p_now)
  ) THEN RETURN 'invalid_session'; END IF;
  SELECT * INTO v_member FROM solo_private.chat_members WHERE user_id = p_user_id;
  v_has_member := FOUND;
  IF v_has_member AND v_member.blocked THEN RETURN 'member_blocked'; END IF;
  IF v_has_member AND v_member.expires_at > p_now THEN RETURN 'member'; END IF;
  IF solo_private.billing_entitled(p_user_id, p_now) THEN RETURN 'member'; END IF;
  IF v_has_member THEN
    RETURN CASE WHEN p_open_access THEN 'free' ELSE 'member_expired' END;
  END IF;
  RETURN CASE WHEN p_open_access THEN 'free' ELSE 'access_denied' END;
END;
$$;

-- Records what Google or Stripe reported for one subscription. Idempotent: the same input
-- gives the same row. A purchase already recorded for another account is never moved
-- (code 'owner_mismatch'). p_replaces is a Play linkedPurchaseToken: that older purchase of
-- the same account is marked 'replaced'.
CREATE FUNCTION public.solo_billing_upsert(
  p_user_id uuid, p_source text, p_external_id text, p_product text, p_plan text, p_status text,
  p_expires_at timestamptz, p_auto_renew boolean, p_is_test boolean, p_replaces text DEFAULT NULL
) RETURNS jsonb
LANGUAGE plpgsql SECURITY INVOKER SET search_path = '' AS $$
DECLARE
  v_now timestamptz := clock_timestamp();
  v_owner uuid;
BEGIN
  IF p_user_id IS NULL OR p_source IS NULL OR p_source NOT IN ('play', 'stripe')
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

-- Marks one subscription revoked (Google voided the purchase). Never un-revoked by upserts.
CREATE FUNCTION public.solo_billing_revoke(p_source text, p_external_id text)
RETURNS jsonb
LANGUAGE plpgsql SECURITY INVOKER SET search_path = '' AS $$
BEGIN
  IF p_source IS NULL OR p_source NOT IN ('play', 'stripe')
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

-- The account's subscriptions (newest expiry first) and whether a manual membership or a
-- block applies. 'pro' matches customer_tier: a block wins, then manual or subscription.
CREATE FUNCTION public.solo_billing_status(p_user_id uuid)
RETURNS jsonb
LANGUAGE plpgsql SECURITY INVOKER SET search_path = '' AS $$
DECLARE
  v_now timestamptz := clock_timestamp();
  v_member solo_private.chat_members%ROWTYPE;
  v_has_member boolean;
  v_manual boolean;
  v_entitled boolean;
BEGIN
  IF p_user_id IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'code', 'invalid_request');
  END IF;
  SELECT * INTO v_member FROM solo_private.chat_members WHERE user_id = p_user_id;
  v_has_member := FOUND;
  v_manual := v_has_member AND NOT v_member.blocked AND v_member.expires_at > v_now;
  v_entitled := solo_private.billing_entitled(p_user_id, v_now);
  RETURN jsonb_build_object('ok', true, 'code', 'ok',
    'blocked', v_has_member AND v_member.blocked,
    'pro', NOT (v_has_member AND v_member.blocked) AND (v_manual OR v_entitled),
    'manual', jsonb_build_object('active', v_manual,
      'expires_at', CASE WHEN v_manual THEN v_member.expires_at END),
    'subscriptions', coalesce((
      SELECT jsonb_agg(jsonb_build_object(
          'source', b.source, 'external_id', b.external_id, 'product', b.product, 'plan', b.plan,
          'status', b.status, 'expires_at', b.expires_at, 'auto_renew', b.auto_renew,
          'is_test', b.is_test, 'created_at', b.created_at, 'updated_at', b.updated_at,
          'entitled', b.expires_at > v_now
            AND b.status IN ('active', 'trialing', 'grace', 'canceled', 'past_due'))
        ORDER BY b.expires_at DESC NULLS LAST, b.updated_at DESC)
      FROM solo_private.billing_subscriptions b WHERE b.user_id = p_user_id), '[]'::jsonb));
END;
$$;

REVOKE ALL ON FUNCTION solo_private.billing_entitled(uuid, timestamptz) FROM PUBLIC, anon, authenticated;
REVOKE ALL ON FUNCTION solo_private.customer_tier(uuid, uuid, timestamptz, boolean) FROM PUBLIC, anon, authenticated;
REVOKE ALL ON FUNCTION public.solo_billing_upsert(uuid, text, text, text, text, text, timestamptz, boolean, boolean, text)
  FROM PUBLIC, anon, authenticated;
REVOKE ALL ON FUNCTION public.solo_billing_revoke(text, text) FROM PUBLIC, anon, authenticated;
REVOKE ALL ON FUNCTION public.solo_billing_status(uuid) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION solo_private.billing_entitled(uuid, timestamptz) TO service_role;
GRANT EXECUTE ON FUNCTION solo_private.customer_tier(uuid, uuid, timestamptz, boolean) TO service_role;
GRANT EXECUTE ON FUNCTION public.solo_billing_upsert(uuid, text, text, text, text, text, timestamptz, boolean, boolean, text)
  TO service_role;
GRANT EXECUTE ON FUNCTION public.solo_billing_revoke(text, text) TO service_role;
GRANT EXECUTE ON FUNCTION public.solo_billing_status(uuid) TO service_role;

COMMIT;
