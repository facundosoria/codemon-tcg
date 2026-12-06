-- Un pago de Mercado Pago corresponde a un solo registro local.

-- Si quedaron ids repetidos, se conserva el del registro aprobado (o el más antiguo).
UPDATE mp_payments
SET mp_payment_id = NULL
WHERE id IN (
    SELECT id
    FROM (
        SELECT id,
               ROW_NUMBER() OVER (
                   PARTITION BY mp_payment_id
                   ORDER BY CASE WHEN status = 'APPROVED' THEN 0 ELSE 1 END, id
               ) AS position
        FROM mp_payments
        WHERE mp_payment_id IS NOT NULL
    ) ranked
    WHERE position > 1
);

DROP INDEX IF EXISTS idx_mp_payments_mp_payment_id;

ALTER TABLE mp_payments
    ADD CONSTRAINT uq_mp_payments_mp_payment_id UNIQUE (mp_payment_id);
