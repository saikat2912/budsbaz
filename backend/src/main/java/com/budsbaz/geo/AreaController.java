package com.budsbaz.geo;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Public area endpoints used during onboarding (S-06) and the area switcher (S-10). */
@RestController
@RequestMapping("/api/v1/areas")
class AreaController {

    private final Areas areas;

    AreaController(Areas areas) {
        this.areas = areas;
    }

    @GetMapping
    List<Area> list() {
        return areas.all();
    }

    @GetMapping("/resolve")
    AreaResolution resolve(@RequestParam double latitude, @RequestParam double longitude) {
        return areas.resolve(latitude, longitude)
                .map(area -> new AreaResolution(true, area))
                .orElseGet(() -> new AreaResolution(false, null));
    }

    record AreaResolution(boolean inServiceArea, Area area) {
    }
}
