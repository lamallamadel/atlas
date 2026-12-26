-- Suite de V212 : le dossier d'une facture émise peut être vide (V233) ; il reste figé, comme son
-- compte et son mois.

CREATE OR REPLACE FUNCTION fee_invoice_request_frozen() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        IF OLD.status IN ('ISSUED', 'PARTIALLY_PAID', 'PAID', 'CREDITED') THEN
            RAISE EXCEPTION 'FEE_INVOICE_ISSUED: document émis, à corriger par un avoir';
        END IF;
        RETURN OLD;
    END IF;
    IF OLD.status IN ('ISSUED', 'PARTIALLY_PAID', 'PAID', 'CREDITED') AND (
            NEW.status NOT IN ('ISSUED', 'PARTIALLY_PAID', 'PAID', 'CREDITED')
            OR NEW.total_ht_cents <> OLD.total_ht_cents
            OR NEW.total_tva_cents <> OLD.total_tva_cents
            OR NEW.total_ttc_cents <> OLD.total_ttc_cents
            OR NEW.kind <> OLD.kind
            OR NEW.dossier_id IS DISTINCT FROM OLD.dossier_id
            OR NEW.account_id IS DISTINCT FROM OLD.account_id
            OR NEW.fee_period IS DISTINCT FROM OLD.fee_period
            OR NEW.billing_party_id IS DISTINCT FROM OLD.billing_party_id
            OR NEW.credited_request_id IS DISTINCT FROM OLD.credited_request_id
            OR NEW.legal_number IS DISTINCT FROM OLD.legal_number
            OR NEW.issued_at IS DISTINCT FROM OLD.issued_at) THEN
        RAISE EXCEPTION 'FEE_INVOICE_ISSUED: document émis, à corriger par un avoir';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;
