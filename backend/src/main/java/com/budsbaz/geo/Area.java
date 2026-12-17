package com.budsbaz.geo;

import java.util.UUID;

/** A named Bengaluru area. Its centre point never leaves the server. */
public record Area(UUID id, String name) {
}
