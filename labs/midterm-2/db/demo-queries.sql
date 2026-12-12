-- Paste into pgAdmin: Servers > Car Rental (css) > Databases > css > Tools > Query Tool

-- 1. Everyone who registered (password_hash starts with {bcrypt}: no plain passwords)
SELECT username, email, full_name, role, status, left(password_hash, 14) AS hash_start, created_at
FROM app_user ORDER BY created_at;

-- 2. Rental requests with the customer who made them
SELECT r.business_key, r.status, r.title, u.username AS customer, r.created_at
FROM rental_request r LEFT JOIN app_user u ON u.id = r.customer_id
ORDER BY r.created_at DESC;

-- 3. How many requests per status
SELECT status, count(*) FROM rental_request GROUP BY status ORDER BY status;

-- 4. Who gave whom access
SELECT g.created_at, t.username AS user_name, g.old_role, g.new_role, m.username AS granted_by
FROM role_grant g
JOIN app_user t ON t.id = g.user_id
LEFT JOIN app_user m ON m.id = g.granted_by
ORDER BY g.created_at DESC;

-- 5. The database refuses a duplicate business key (error 23505)
-- INSERT INTO rental_request (id, business_key, status, title)
-- VALUES (gen_random_uuid(), 'RR-1001', 'REQUESTED', 'duplicate');
