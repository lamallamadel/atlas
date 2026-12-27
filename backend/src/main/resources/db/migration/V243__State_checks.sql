-- États des factures, mandats et signatures tenus par la base (défaut n° 9).
ALTER TABLE fee_invoice_request ADD CONSTRAINT ck_fee_invoice_request_status CHECK (status IN
    ('DRAFT', 'READY', 'ISSUING', 'ISSUED', 'PARTIALLY_PAID', 'PAID', 'CREDITED', 'REVIEW', 'CANCELLED'));
ALTER TABLE fee_payment ADD CONSTRAINT ck_fee_payment_status CHECK (status IN ('RECORDED', 'REVIEW', 'CANCELLED'));
ALTER TABLE agency_invoice ADD CONSTRAINT ck_agency_invoice_status CHECK (status IN ('OPEN', 'PAID', 'VOID'));
ALTER TABLE mandate ADD CONSTRAINT ck_mandate_status CHECK (status IN
    ('MANDATE_PENDING_SIGNATURE', 'MANDATE_ACTIVE', 'MANDATE_COMPLETED', 'MANDATE_TERMINATED', 'MANDATE_EXPIRED'));
ALTER TABLE mandate_request ADD CONSTRAINT ck_mandate_request_status CHECK (status IN
    ('MREQ_DRAFT', 'MREQ_OPEN', 'MREQ_AWARDED', 'MREQ_EXPIRED', 'MREQ_CANCELLED'));
ALTER TABLE mandate_proposal ADD CONSTRAINT ck_mandate_proposal_status CHECK (status IN
    ('MPROP_SENT', 'MPROP_SHORTLISTED', 'MPROP_ACCEPTED', 'MPROP_DECLINED', 'MPROP_WITHDRAWN', 'MPROP_EXPIRED'));
ALTER TABLE mandate_offer ADD CONSTRAINT ck_mandate_offer_status CHECK (status IN
    ('OFFER_PENDING', 'OFFER_ACCEPTED', 'OFFER_REFUSED', 'OFFER_COUNTERED', 'OFFER_WITHDRAWN'));
ALTER TABLE signature_request ADD CONSTRAINT ck_signature_request_status CHECK (status IN
    ('PENDING', 'SENT', 'VIEWED', 'SIGNED', 'COMPLETED', 'DECLINED', 'VOIDED', 'EXPIRED'));
