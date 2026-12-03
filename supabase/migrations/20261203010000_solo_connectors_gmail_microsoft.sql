-- SOLO AI connectors v3: Gmail (send after Confirm; read for allowlisted test accounts) and
-- Outlook / Microsoft 365 (calendar, contacts), plus key rotation for Microsoft, which issues a
-- new refresh token when one is used. Run once in the Supabase SQL editor before deploying the
-- matching server (joshuawayzwright/solo-commerce PR #79).
BEGIN;

ALTER TABLE solo_private.connections DROP CONSTRAINT connections_provider_check;
ALTER TABLE solo_private.connections ADD CONSTRAINT connections_provider_check
  CHECK (provider IN ('google_calendar', 'google_contacts', 'google_tasks', 'google_drive',
    'google_gmail_send', 'google_gmail_read', 'microsoft_calendar', 'microsoft_contacts'));

CREATE OR REPLACE FUNCTION public.solo_connection_save(
  p_user_id uuid, p_session_id uuid, p_provider text, p_ciphertext text, p_scopes text
) RETURNS jsonb
LANGUAGE plpgsql SECURITY INVOKER SET search_path = '' AS $$
DECLARE
  v_tier text;
BEGIN
  IF p_provider IS NULL OR p_provider NOT IN ('google_calendar', 'google_contacts', 'google_tasks', 'google_drive',
      'google_gmail_send', 'google_gmail_read', 'microsoft_calendar', 'microsoft_contacts')
    OR p_ciphertext IS NULL OR length(p_ciphertext) NOT BETWEEN 40 AND 8192
    OR p_scopes IS NULL OR length(p_scopes) > 1000 THEN
    RETURN jsonb_build_object('ok', false, 'code', 'invalid_request');
  END IF;
  v_tier := solo_private.connection_tier(p_user_id, p_session_id);
  IF v_tier NOT IN ('member', 'free') THEN
    RETURN jsonb_build_object('ok', false, 'code', v_tier);
  END IF;
  INSERT INTO solo_private.connections (user_id, provider, token_ciphertext, scopes, connected_at)
    VALUES (p_user_id, p_provider, p_ciphertext, p_scopes, clock_timestamp())
    ON CONFLICT (user_id, provider) DO UPDATE
      SET token_ciphertext = excluded.token_ciphertext, scopes = excluded.scopes,
          connected_at = excluded.connected_at, last_used_at = NULL;
  RETURN jsonb_build_object('ok', true, 'code', 'saved', 'tier', v_tier);
END;
$$;

-- Replaces a stored key after Microsoft rotated it. Only updates a connection that still holds
-- the old key: never recreates a disconnected one or overwrites a newer sign-in.
CREATE OR REPLACE FUNCTION public.solo_connection_rotate(
  p_user_id uuid, p_session_id uuid, p_provider text, p_old_ciphertext text, p_ciphertext text
) RETURNS jsonb
LANGUAGE plpgsql SECURITY INVOKER SET search_path = '' AS $$
DECLARE
  v_tier text;
BEGIN
  IF p_provider IS NULL OR p_provider NOT IN ('microsoft_calendar', 'microsoft_contacts')
    OR p_old_ciphertext IS NULL OR length(p_old_ciphertext) NOT BETWEEN 40 AND 8192
    OR p_ciphertext IS NULL OR length(p_ciphertext) NOT BETWEEN 40 AND 8192 THEN
    RETURN jsonb_build_object('ok', false, 'code', 'invalid_request');
  END IF;
  v_tier := solo_private.connection_tier(p_user_id, p_session_id);
  IF v_tier NOT IN ('member', 'free') THEN
    RETURN jsonb_build_object('ok', false, 'code', v_tier);
  END IF;
  UPDATE solo_private.connections SET token_ciphertext = p_ciphertext
    WHERE user_id = p_user_id AND provider = p_provider AND token_ciphertext = p_old_ciphertext;
  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', true, 'code', 'not_rotated', 'tier', v_tier);
  END IF;
  RETURN jsonb_build_object('ok', true, 'code', 'rotated', 'tier', v_tier);
END;
$$;
REVOKE ALL ON FUNCTION public.solo_connection_rotate(uuid, uuid, text, text, text) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.solo_connection_rotate(uuid, uuid, text, text, text) TO service_role;

COMMIT;
