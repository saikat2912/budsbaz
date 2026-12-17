-- Seed data for local development and launch.
-- TODO-VERIFY: area centre points are approximate and must be checked on a map before launch.

INSERT INTO areas (name, centre) VALUES
    ('Koramangala',     ST_SetSRID(ST_MakePoint(77.6245, 12.9352), 4326)::geography),
    ('HSR Layout',      ST_SetSRID(ST_MakePoint(77.6474, 12.9116), 4326)::geography),
    ('BTM Layout',      ST_SetSRID(ST_MakePoint(77.6101, 12.9166), 4326)::geography),
    ('Bellandur',       ST_SetSRID(ST_MakePoint(77.6784, 12.9304), 4326)::geography),
    ('Indiranagar',     ST_SetSRID(ST_MakePoint(77.6408, 12.9784), 4326)::geography),
    ('Jayanagar',       ST_SetSRID(ST_MakePoint(77.5938, 12.9250), 4326)::geography),
    ('Marathahalli',    ST_SetSRID(ST_MakePoint(77.7011, 12.9569), 4326)::geography),
    ('Whitefield',      ST_SetSRID(ST_MakePoint(77.7500, 12.9698), 4326)::geography),
    ('Electronic City', ST_SetSRID(ST_MakePoint(77.6602, 12.8452), 4326)::geography),
    ('SP Road',         ST_SetSRID(ST_MakePoint(77.5790, 12.9655), 4326)::geography);

-- Launch catalog brands. Models, families and model numbers are entered through the
-- admin catalog editor after verification — never seeded from guesses.
INSERT INTO brands (name, slug) VALUES
    ('Apple',    'apple'),
    ('Samsung',  'samsung'),
    ('OnePlus',  'oneplus'),
    ('Nothing',  'nothing'),
    ('Sony',     'sony'),
    ('JBL',      'jbl'),
    ('boAt',     'boat'),
    ('Noise',    'noise');

INSERT INTO settings (key, value) VALUES
    ('ads.enabled',          'false'::jsonb),
    ('app.min_version',      '"0.1.0"'::jsonb),
    ('otp.max_per_hour',     '5'::jsonb);
