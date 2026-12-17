package com.budsbaz.geo;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import com.budsbaz.platform.ApiException;

/** Bengaluru areas and the service-area check. The only code that reads the {@code areas} table. */
@Service
public class Areas {

    /** TODO-VERIFY: approximate city centre and service radius; replace with a proper boundary later. */
    static final double CITY_CENTRE_LATITUDE = 12.9716;
    static final double CITY_CENTRE_LONGITUDE = 77.5946;
    static final double SERVICE_RADIUS_METRES = 35_000;

    private final JdbcClient jdbc;

    public Areas(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<Area> all() {
        return jdbc.sql("select id, name from areas order by name")
                .query(Areas::mapArea)
                .list();
    }

    public Optional<Area> byId(UUID id) {
        return jdbc.sql("select id, name from areas where id = :id")
                .param("id", id)
                .query(Areas::mapArea)
                .optional();
    }

    /**
     * The nearest area to a point, or empty when the point is outside the Bengaluru service area.
     *
     * @throws ApiException {@code location.invalid} when the coordinates are not on Earth
     */
    public Optional<Area> resolve(double latitude, double longitude) {
        requireValidCoordinates(latitude, longitude);
        return jdbc.sql("""
                        select id, name from areas
                        where ST_DWithin(ST_SetSRID(ST_MakePoint(:lon, :lat), 4326)::geography,
                                         ST_SetSRID(ST_MakePoint(:centreLon, :centreLat), 4326)::geography,
                                         :radius)
                        order by centre <-> ST_SetSRID(ST_MakePoint(:lon, :lat), 4326)::geography
                        limit 1
                        """)
                .param("lat", latitude)
                .param("lon", longitude)
                .param("centreLat", CITY_CENTRE_LATITUDE)
                .param("centreLon", CITY_CENTRE_LONGITUDE)
                .param("radius", SERVICE_RADIUS_METRES)
                .query(Areas::mapArea)
                .optional();
    }

    public static void requireValidCoordinates(double latitude, double longitude) {
        if (Double.isNaN(latitude) || Double.isNaN(longitude)
                || latitude < -90 || latitude > 90 || longitude < -180 || longitude > 180) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "location.invalid", "Coordinates are out of range");
        }
    }

    private static Area mapArea(ResultSet rs, int rowNum) throws SQLException {
        return new Area(rs.getObject("id", UUID.class), rs.getString("name"));
    }
}
