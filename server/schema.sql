CREATE SCHEMA IF NOT EXISTS kstolu;
SET search_path TO kstolu;
CREATE TABLE IF NOT EXISTS users (
 id integer GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 phone text UNIQUE NOT NULL, password_hash text NOT NULL,
 name text NOT NULL, address text NOT NULL DEFAULT '',
 role text NOT NULL DEFAULT 'CUSTOMER' CHECK (role IN ('CUSTOMER','ADMIN')),
 bonus integer NOT NULL DEFAULT 0 CHECK(bonus>=0),
 created_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE IF NOT EXISTS sessions (
 token_hash text PRIMARY KEY, user_id integer REFERENCES users NOT NULL,
 expires timestamptz NOT NULL DEFAULT now()+interval '30 days'
);
CREATE TABLE IF NOT EXISTS categories (
 id integer GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 parent_id integer REFERENCES categories, code text UNIQUE NOT NULL,
 name text NOT NULL, active boolean NOT NULL DEFAULT true,
 UNIQUE NULLS NOT DISTINCT(parent_id,name)
);
CREATE TABLE IF NOT EXISTS dishes (
 id integer GENERATED ALWAYS AS IDENTITY PRIMARY KEY, category_id integer REFERENCES categories NOT NULL,
 name text NOT NULL, description text NOT NULL, portion text NOT NULL,
 photo integer NOT NULL CHECK(photo BETWEEN 0 AND 16), price_minor integer NOT NULL CHECK(price_minor>0),
 available boolean NOT NULL DEFAULT true, extras text[] NOT NULL
);
CREATE TABLE IF NOT EXISTS dish_photos (
 dish_id integer PRIMARY KEY REFERENCES dishes ON DELETE CASCADE,
 photo_key uuid UNIQUE NOT NULL,
 jpeg bytea NOT NULL
);
CREATE TABLE IF NOT EXISTS orders (
 id integer GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 user_id integer NOT NULL REFERENCES users, request_key uuid NOT NULL, fingerprint text NOT NULL,
 recipient text NOT NULL, phone text NOT NULL, address text NOT NULL,
 total_minor integer NOT NULL CHECK(total_minor>0), spent integer NOT NULL CHECK(spent>=0),
 earned integer NOT NULL CHECK(earned>=0), payment text NOT NULL DEFAULT 'DEMO_PAID',
 status text NOT NULL DEFAULT 'ACCEPTED' CHECK(status IN ('ACCEPTED','PREPARING','ON_THE_WAY','DELIVERED','CANCELLED')),
 created_at timestamptz NOT NULL DEFAULT now(), UNIQUE(user_id,request_key)
);
CREATE TABLE IF NOT EXISTS order_items (
 order_id integer NOT NULL REFERENCES orders, dish_id integer REFERENCES dishes ON DELETE SET NULL, name text NOT NULL,
 portion text NOT NULL, price_minor integer NOT NULL CHECK(price_minor>0), quantity integer NOT NULL CHECK(quantity BETWEEN 1 AND 99),
 extras text[] NOT NULL, item_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 UNIQUE(order_id,dish_id)
);
-- Migrate existing receipts in the same transaction as the schema update.
DO $$
BEGIN
 IF NOT EXISTS (SELECT FROM information_schema.columns
                WHERE table_schema='kstolu' AND table_name='order_items' AND column_name='item_id') THEN
  ALTER TABLE order_items ADD COLUMN item_id bigint GENERATED ALWAYS AS IDENTITY;
  ALTER TABLE order_items DROP CONSTRAINT order_items_pkey, DROP CONSTRAINT order_items_dish_id_fkey;
  ALTER TABLE order_items ALTER COLUMN dish_id DROP NOT NULL,
   ADD PRIMARY KEY(item_id), ADD UNIQUE(order_id,dish_id),
   ADD FOREIGN KEY(dish_id) REFERENCES dishes(id) ON DELETE SET NULL;
 END IF;
END $$;
CREATE TABLE IF NOT EXISTS order_status_history (
 id integer GENERATED ALWAYS AS IDENTITY PRIMARY KEY, order_id integer NOT NULL REFERENCES orders,
 changed_by integer NOT NULL REFERENCES users, status text NOT NULL, changed_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS order_owner ON orders(user_id,created_at DESC);
CREATE INDEX IF NOT EXISTS order_history ON order_status_history(order_id,id);
CREATE INDEX IF NOT EXISTS dish_group ON dishes(category_id);
CREATE INDEX IF NOT EXISTS item_dish ON order_items(dish_id);
