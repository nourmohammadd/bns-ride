-- BNS Ride: Google Maps integration (database changes)
--
-- You normally do NOT need to run this file: the backend uses spring.jpa.hibernate.ddl-auto=update,
-- so Hibernate adds these columns and the new table on the next start.
-- It is here for documentation and for databases whose schema is managed by hand (MySQL 8).
--
-- Every new column is NULLable and nothing existing is changed or dropped, so all existing
-- users, trips, bookings, ratings, chats and documents stay as they are. Rows created before
-- this change simply have no coordinates; the code treats them as "scheduled ride, no map".

ALTER TABLE trips
  ADD COLUMN ride_type              VARCHAR(20) NULL,   -- NULL/SCHEDULED = scheduled ride, INSTANT = leaves now
  ADD COLUMN origin_latitude        DOUBLE      NULL,
  ADD COLUMN origin_longitude       DOUBLE      NULL,
  ADD COLUMN destination_latitude   DOUBLE      NULL,
  ADD COLUMN destination_longitude  DOUBLE      NULL,
  ADD COLUMN route_polyline         TEXT        NULL,   -- Google encoded polyline of the planned route
  ADD COLUMN route_distance_meters  INT         NULL,
  ADD COLUMN route_duration_seconds INT         NULL;

ALTER TABLE bookings
  ADD COLUMN pickup_latitude        DOUBLE       NULL,  -- TO_UNIVERSITY: where to pick the passenger up
  ADD COLUMN pickup_longitude       DOUBLE       NULL,
  ADD COLUMN pickup_label           VARCHAR(120) NULL,
  ADD COLUMN dropoff_latitude       DOUBLE       NULL,  -- FROM_UNIVERSITY: where to drop the passenger off
  ADD COLUMN dropoff_longitude      DOUBLE       NULL,
  ADD COLUMN dropoff_label          VARCHAR(120) NULL,
  ADD COLUMN requested_pickup_time  DATETIME(6)  NULL;  -- preferred pickup time (scheduled rides)

ALTER TABLE universities
  ADD COLUMN latitude  DOUBLE NULL,
  ADD COLUMN longitude DOUBLE NULL;

-- The driver's latest position, one row per trip, deleted when the trip ends.
CREATE TABLE IF NOT EXISTS trip_live_locations (
  trip_id                  BIGINT      NOT NULL PRIMARY KEY,
  driver_id                BIGINT      NOT NULL,
  latitude                 DOUBLE      NULL,
  longitude                DOUBLE      NULL,
  accuracy_meters          DOUBLE      NULL,
  heading_degrees          DOUBLE      NULL,
  speed_meters_per_second  DOUBLE      NULL,
  sharing                  BIT(1)      NULL,
  updated_at               DATETIME(6) NULL,
  CONSTRAINT fk_trip_live_locations_trip   FOREIGN KEY (trip_id)   REFERENCES trips (id),
  CONSTRAINT fk_trip_live_locations_driver FOREIGN KEY (driver_id) REFERENCES users (id)
);

-- Birzeit campus (the backend also fills this in by itself on start-up, see GeoDataSeeder).
UPDATE universities SET latitude = 31.9582, longitude = 35.1809
 WHERE name = 'Birzeit University' AND latitude IS NULL;

-- Other campuses are left empty on purpose (drivers can pin the campus on the map instead).
-- To save one, read its coordinates from Google Maps (right-click the campus gate) and run:
--   UPDATE universities SET latitude = <LATITUDE>, longitude = <LONGITUDE> WHERE name = '<UNIVERSITY NAME>';
