CREATE TABLE users (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    full_name text NOT NULL CHECK (char_length(btrim(full_name)) BETWEEN 2 AND 120),
    email text NOT NULL CHECK (char_length(email) <= 254),
    phone_e164 text NOT NULL CHECK (phone_e164 ~ '^[+][1-9][0-9]{7,14}$'),
    password_hash text NOT NULL CHECK (char_length(password_hash) >= 20),
    role text NOT NULL CHECK (role IN ('CUSTOMER', 'WORKER', 'ADMIN')),
    account_status text NOT NULL DEFAULT 'ACTIVE' CHECK (account_status IN ('ACTIVE', 'SUSPENDED', 'DEACTIVATED')),
    created_at timestamptz NOT NULL DEFAULT now() CHECK (isfinite(created_at)),
    updated_at timestamptz NOT NULL DEFAULT now() CHECK (isfinite(updated_at))
);
CREATE UNIQUE INDEX ux_users_email_lower ON users (lower(email));
CREATE UNIQUE INDEX ux_users_phone_e164 ON users (phone_e164);

CREATE TABLE worker_profiles (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id bigint NOT NULL UNIQUE REFERENCES users(id),
    bio text CHECK (char_length(bio) <= 2000),
    experience_years smallint NOT NULL DEFAULT 0 CHECK (experience_years BETWEEN 0 AND 80),
    rate_amount numeric(12,2),
    rate_unit text,
    currency_code char(3) NOT NULL DEFAULT 'INR' CHECK (currency_code = 'INR'),
    city text NOT NULL CHECK (char_length(btrim(city)) BETWEEN 1 AND 120),
    area text NOT NULL CHECK (char_length(btrim(area)) BETWEEN 1 AND 160),
    latitude numeric(9,6) CHECK (latitude IS NULL OR (latitude <> 'NaN'::numeric AND latitude BETWEEN -90 AND 90)),
    longitude numeric(9,6) CHECK (longitude IS NULL OR (longitude <> 'NaN'::numeric AND longitude BETWEEN -180 AND 180)),
    service_radius_km numeric(6,2) NOT NULL DEFAULT 10.00 CHECK (service_radius_km <> 'NaN'::numeric AND service_radius_km > 0 AND service_radius_km <= 200),
    verification_status text NOT NULL DEFAULT 'UNVERIFIED' CHECK (verification_status IN ('UNVERIFIED', 'PENDING', 'VERIFIED', 'REJECTED')),
    created_at timestamptz NOT NULL DEFAULT now() CHECK (isfinite(created_at)),
    updated_at timestamptz NOT NULL DEFAULT now() CHECK (isfinite(updated_at)),
    CONSTRAINT worker_profiles_rate_pair_ck CHECK (
        (rate_amount IS NULL AND rate_unit IS NULL) OR
        (rate_amount IS NOT NULL AND rate_amount <> 'NaN'::numeric AND rate_amount > 0 AND rate_unit IS NOT NULL AND rate_unit IN ('HOUR', 'DAY', 'JOB'))
    ),
    CONSTRAINT worker_profiles_coordinates_ck CHECK ((latitude IS NULL AND longitude IS NULL) OR (latitude IS NOT NULL AND longitude IS NOT NULL))
);
CREATE INDEX ix_worker_profiles_discovery ON worker_profiles (city, area, verification_status)
    WHERE verification_status IN ('UNVERIFIED', 'PENDING', 'VERIFIED');

CREATE TABLE service_categories (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name text NOT NULL CHECK (char_length(btrim(name)) BETWEEN 2 AND 80),
    slug text NOT NULL UNIQUE CHECK (slug ~ '^[a-z0-9]+(?:-[a-z0-9]+)*$'),
    is_active boolean NOT NULL DEFAULT true,
    created_at timestamptz NOT NULL DEFAULT now() CHECK (isfinite(created_at)),
    updated_at timestamptz NOT NULL DEFAULT now() CHECK (isfinite(updated_at))
);
CREATE UNIQUE INDEX ux_service_categories_name_lower ON service_categories (lower(name));

CREATE TABLE skills (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    category_id bigint NOT NULL REFERENCES service_categories(id),
    name text NOT NULL CHECK (char_length(btrim(name)) BETWEEN 2 AND 100),
    is_active boolean NOT NULL DEFAULT true,
    created_at timestamptz NOT NULL DEFAULT now() CHECK (isfinite(created_at)),
    updated_at timestamptz NOT NULL DEFAULT now() CHECK (isfinite(updated_at))
);
CREATE UNIQUE INDEX ux_skills_category_name_lower ON skills (category_id, lower(name));
CREATE INDEX ix_skills_active_category ON skills (category_id, id) WHERE is_active;

CREATE TABLE worker_skills (
    worker_id bigint NOT NULL REFERENCES worker_profiles(id),
    skill_id bigint NOT NULL REFERENCES skills(id),
    created_at timestamptz NOT NULL DEFAULT now() CHECK (isfinite(created_at)),
    PRIMARY KEY (worker_id, skill_id)
);
CREATE INDEX ix_worker_skills_skill_worker ON worker_skills (skill_id, worker_id);
