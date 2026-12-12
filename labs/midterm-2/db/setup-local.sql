-- Only if you run PostgreSQL on your own machine (not docker compose).
-- Run once as the postgres superuser (pgAdmin: Query Tool on the "postgres" database).
CREATE ROLE css LOGIN PASSWORD 'css';
CREATE DATABASE css OWNER css;
