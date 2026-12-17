-- Seed SYSTEM_TREASURY plus 8 hot-account clearing shards and 8 fee shards per currency
DO $$
DECLARE
    curr TEXT;
    idx INT;
BEGIN
    FOREACH curr IN ARRAY ARRAY['USD', 'EUR', 'INR', 'GBP'] LOOP
        INSERT INTO accounts (id, account_number, owner_user_id, institution_code, account_type, shard_index, currency, balance, reserved_balance, status)
        VALUES (
            md5('SYSTEM_TREASURY_' || curr)::uuid,
            'SYS-TREASURY-' || curr,
            NULL,
            'SYS_CENTRAL',
            'SYSTEM_TREASURY',
            NULL,
            curr,
            0.0000,
            0.0000,
            'ACTIVE'
        )
        ON CONFLICT (account_number) DO NOTHING;

        FOR idx IN 0..7 LOOP
            INSERT INTO accounts (id, account_number, owner_user_id, institution_code, account_type, shard_index, currency, balance, reserved_balance, status)
            VALUES (
                md5('SYSTEM_CLEARING_' || curr || '_' || idx)::uuid,
                'SYS-CLEARING-' || curr || '-S' || idx,
                NULL,
                'SYS_CENTRAL',
                'SYSTEM_CLEARING_SHARD',
                idx,
                curr,
                0.0000,
                0.0000,
                'ACTIVE'
            )
            ON CONFLICT (account_number) DO NOTHING;

            INSERT INTO accounts (id, account_number, owner_user_id, institution_code, account_type, shard_index, currency, balance, reserved_balance, status)
            VALUES (
                md5('SYSTEM_FEE_' || curr || '_' || idx)::uuid,
                'SYS-FEE-' || curr || '-S' || idx,
                NULL,
                'SYS_CENTRAL',
                'SYSTEM_FEE_SHARD',
                idx,
                curr,
                0.0000,
                0.0000,
                'ACTIVE'
            )
            ON CONFLICT (account_number) DO NOTHING;
        END LOOP;
    END LOOP;
END $$;
