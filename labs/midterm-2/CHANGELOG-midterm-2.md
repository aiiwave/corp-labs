# Midterm 2 changelog

- Users in PostgreSQL: `app_user` (BCrypt hash, role, status), `role_grant` (who gave whom access), FK `rental_request.customer_id`
- Sign-up (`POST /api/v1/auth/register`) and DB-backed login; four roles USER / AGENT / MANAGER / ADMIN
- Customer page, agent page, manager page (approve + users and access), admin overview
- pgAdmin in docker compose, pre-registered server
- CI on every push, CD (image to ghcr.io) only from `main` after a green build
