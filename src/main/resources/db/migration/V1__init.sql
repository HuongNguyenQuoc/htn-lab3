-- ============================================================
-- Lab3 HTN: Smart Farm (3.1) + LED Advertising Board (3.2)
-- ============================================================

-- 1. Profiles (synced automatically from Supabase auth.users)
CREATE TABLE public.profiles (
    id          UUID PRIMARY KEY REFERENCES auth.users(id) ON DELETE CASCADE,
    email       VARCHAR(255) NOT NULL UNIQUE,
    full_name   VARCHAR(255) NOT NULL DEFAULT '',
    role        VARCHAR(20)  NOT NULL DEFAULT 'USER' CHECK (role IN ('ADMIN', 'USER')),
    active      BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE OR REPLACE FUNCTION public.handle_auth_user_sync()
RETURNS TRIGGER
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_role      VARCHAR(20);
    v_full_name VARCHAR(255);
    v_active    BOOLEAN;
BEGIN
    v_role := UPPER(COALESCE(NEW.raw_app_meta_data->>'role', 'USER'));
    IF v_role NOT IN ('ADMIN', 'USER') THEN
        v_role := 'USER';
    END IF;

    v_full_name := COALESCE(NEW.raw_user_meta_data->>'full_name', '');
    v_active := (NEW.banned_until IS NULL OR NEW.banned_until <= NOW());

    INSERT INTO public.profiles (id, email, full_name, role, active, created_at, updated_at)
    VALUES (NEW.id, COALESCE(NEW.email, ''), v_full_name, v_role, v_active, NOW(), NOW())
    ON CONFLICT (id) DO UPDATE SET
        email      = EXCLUDED.email,
        full_name  = EXCLUDED.full_name,
        role       = EXCLUDED.role,
        active     = EXCLUDED.active,
        updated_at = NOW();

    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS on_auth_user_sync ON auth.users;
CREATE TRIGGER on_auth_user_sync
    AFTER INSERT OR UPDATE ON auth.users
    FOR EACH ROW
    EXECUTE FUNCTION public.handle_auth_user_sync();

INSERT INTO public.profiles (id, email, full_name, role, active, created_at, updated_at)
SELECT
    u.id,
    COALESCE(u.email, ''),
    COALESCE(u.raw_user_meta_data->>'full_name', ''),
    CASE
        WHEN UPPER(COALESCE(u.raw_app_meta_data->>'role', 'USER')) = 'ADMIN' THEN 'ADMIN'
        ELSE 'USER'
    END,
    (u.banned_until IS NULL OR u.banned_until <= NOW()),
    NOW(),
    NOW()
FROM auth.users u
ON CONFLICT (id) DO NOTHING;

-- 2. Devices (shared for farm and led)
CREATE TABLE public.devices (
    id          BIGSERIAL    PRIMARY KEY,
    uid         VARCHAR(64)  NOT NULL UNIQUE,
    type        VARCHAR(16)  NOT NULL CHECK (type IN ('farm', 'led')),
    name        VARCHAR(120) NOT NULL,
    location    VARCHAR(255) NOT NULL DEFAULT '',
    owner_id    UUID         REFERENCES public.profiles(id) ON DELETE SET NULL,
    online      BOOLEAN      NOT NULL DEFAULT FALSE,
    last_seen   TIMESTAMPTZ,
    status_json TEXT,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_devices_owner_id ON public.devices(owner_id);
CREATE INDEX idx_devices_type     ON public.devices(type);

-- 3. Farm telemetry readings
CREATE TABLE public.telemetry (
    id         BIGSERIAL        PRIMARY KEY,
    device_id  BIGINT           NOT NULL REFERENCES public.devices(id) ON DELETE CASCADE,
    ts         TIMESTAMPTZ      NOT NULL DEFAULT NOW(),
    temp       DOUBLE PRECISION,
    hum        DOUBLE PRECISION,
    lux        DOUBLE PRECISION,
    soil       DOUBLE PRECISION,
    water      DOUBLE PRECISION,
    pump       BOOLEAN          NOT NULL DEFAULT FALSE,
    fan        BOOLEAN          NOT NULL DEFAULT FALSE,
    lamp       BOOLEAN          NOT NULL DEFAULT FALSE,
    mode       VARCHAR(16)      NOT NULL DEFAULT 'AUTO'
);

CREATE INDEX idx_telemetry_device_ts ON public.telemetry(device_id, ts DESC);

-- 4. Farm auto thresholds (1-to-1 with farm device)
CREATE TABLE public.farm_settings (
    device_id   BIGINT           PRIMARY KEY REFERENCES public.devices(id) ON DELETE CASCADE,
    mode        VARCHAR(16)      NOT NULL DEFAULT 'AUTO' CHECK (mode IN ('AUTO', 'MANUAL')),
    soil_min    DOUBLE PRECISION NOT NULL DEFAULT 30.0,
    soil_max    DOUBLE PRECISION NOT NULL DEFAULT 60.0,
    temp_max    DOUBLE PRECISION NOT NULL DEFAULT 32.0,
    light_min   DOUBLE PRECISION NOT NULL DEFAULT 300.0,
    water_min   DOUBLE PRECISION NOT NULL DEFAULT 15.0,
    updated_at  TIMESTAMPTZ      NOT NULL DEFAULT NOW()
);

-- 5. LED advertising content & operating schedule (1-to-1 with led device)
CREATE TABLE public.led_contents (
    device_id        BIGINT      PRIMARY KEY REFERENCES public.devices(id) ON DELETE CASCADE,
    playlist_json    TEXT        NOT NULL DEFAULT '[]',
    brightness       INTEGER     NOT NULL DEFAULT 8 CHECK (brightness BETWEEN 0 AND 15),
    auto_brightness  BOOLEAN     NOT NULL DEFAULT FALSE,
    power            BOOLEAN     NOT NULL DEFAULT TRUE,
    schedule_enabled BOOLEAN     NOT NULL DEFAULT FALSE,
    on_time          VARCHAR(5),
    off_time         VARCHAR(5),
    version          INTEGER     NOT NULL DEFAULT 1,
    updated_at       TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 6. Farm schedules (timed pump/fan/lamp control)
CREATE TABLE public.schedules (
    id           BIGSERIAL    PRIMARY KEY,
    device_id    BIGINT       NOT NULL REFERENCES public.devices(id) ON DELETE CASCADE,
    name         VARCHAR(120) NOT NULL DEFAULT '',
    target       VARCHAR(16)  NOT NULL CHECK (target IN ('pump', 'fan', 'lamp')),
    action       VARCHAR(16)  NOT NULL DEFAULT 'ON' CHECK (action IN ('ON', 'OFF')),
    run_time     VARCHAR(5)   NOT NULL,
    days_of_week VARCHAR(32)  NOT NULL DEFAULT '1,2,3,4,5,6,7',
    duration_sec INTEGER      NOT NULL DEFAULT 30 CHECK (duration_sec >= 0),
    enabled      BOOLEAN      NOT NULL DEFAULT TRUE,
    last_run_at  TIMESTAMPTZ,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_schedules_device_id ON public.schedules(device_id);

-- 7. Alerts
CREATE TABLE public.alerts (
    id              BIGSERIAL   PRIMARY KEY,
    device_id       BIGINT      NOT NULL REFERENCES public.devices(id) ON DELETE CASCADE,
    level           VARCHAR(16) NOT NULL CHECK (level IN ('INFO', 'WARN', 'CRITICAL')),
    code            VARCHAR(64) NOT NULL,
    message         TEXT        NOT NULL,
    acknowledged    BOOLEAN     NOT NULL DEFAULT FALSE,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    acknowledged_at TIMESTAMPTZ
);

CREATE INDEX idx_alerts_device_created ON public.alerts(device_id, created_at DESC);

-- 8. Activity logs
CREATE TABLE public.activity_logs (
    id          BIGSERIAL    PRIMARY KEY,
    actor_id    UUID         REFERENCES public.profiles(id) ON DELETE SET NULL,
    actor_email VARCHAR(255),
    device_uid  VARCHAR(64),
    action      VARCHAR(64)  NOT NULL,
    detail      TEXT,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_activity_logs_created ON public.activity_logs(created_at DESC);

-- 9. Enable Row Level Security on all tables (no public policies -> only postgres/server can access)
ALTER TABLE public.profiles      ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.devices       ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.telemetry     ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.farm_settings ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.led_contents  ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.schedules     ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.alerts        ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.activity_logs ENABLE ROW LEVEL SECURITY;
