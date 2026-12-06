CREATE TABLE bookable_resource (
    id UUID PRIMARY KEY,
    name TEXT NOT NULL CHECK (char_length(name) BETWEEN 1 AND 120)
);

CREATE TABLE reservation (
    id UUID PRIMARY KEY,
    resource_id UUID NOT NULL REFERENCES bookable_resource (id),
    starts_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT reservation_slot_unique UNIQUE (resource_id, starts_at),
    CONSTRAINT reservation_half_hour CHECK (
        starts_at = date_bin(INTERVAL '30 minutes', starts_at, TIMESTAMPTZ '2000-01-01 00:00:00+00')
    )
);

INSERT INTO bookable_resource (id, name) VALUES
    ('3f0a8093-a721-4e1a-a1c7-ae3224c54901', 'Sala Norte'),
    ('3f0a8093-a721-4e1a-a1c7-ae3224c54902', 'Sala Sur');
