-- SF-25, R-CPT-03 : une facture ou un avoir émis est figé. Seuls son état de paiement et son
-- montant réglé évoluent ; le reste, ses lignes et sa suppression sont refusés en base, en plus du
-- refus dans l'entité (FeeInvoiceRequest).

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
            OR NEW.dossier_id <> OLD.dossier_id
            OR NEW.billing_party_id IS DISTINCT FROM OLD.billing_party_id
            OR NEW.credited_request_id IS DISTINCT FROM OLD.credited_request_id
            OR NEW.legal_number IS DISTINCT FROM OLD.legal_number
            OR NEW.issued_at IS DISTINCT FROM OLD.issued_at) THEN
        RAISE EXCEPTION 'FEE_INVOICE_ISSUED: document émis, à corriger par un avoir';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_fee_invoice_request_frozen
    BEFORE UPDATE OR DELETE ON fee_invoice_request
    FOR EACH ROW EXECUTE FUNCTION fee_invoice_request_frozen();

CREATE OR REPLACE FUNCTION fee_invoice_line_frozen() RETURNS trigger AS $$
DECLARE
    parent_id BIGINT;
    parent_status VARCHAR(16);
BEGIN
    IF TG_OP = 'DELETE' THEN
        parent_id := OLD.request_id;
    ELSE
        parent_id := NEW.request_id;
    END IF;
    SELECT status INTO parent_status FROM fee_invoice_request WHERE id = parent_id;
    IF parent_status IN ('ISSUED', 'PARTIALLY_PAID', 'PAID', 'CREDITED') THEN
        RAISE EXCEPTION 'FEE_INVOICE_ISSUED: les lignes d''un document émis sont figées';
    END IF;
    IF TG_OP = 'DELETE' THEN
        RETURN OLD;
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_fee_invoice_line_frozen
    BEFORE INSERT OR UPDATE OR DELETE ON fee_invoice_line
    FOR EACH ROW EXECUTE FUNCTION fee_invoice_line_frozen();
