package com.drivingschool.service;

import com.drivingschool.model.PracticeRoute;
import com.drivingschool.model.RouteCheckpoint;
import com.drivingschool.repository.PracticeRouteRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

/**
 * Bucharest Practice & DRPCIV Exam Route Generator Service.
 * Builds authentic GPS waypoint routes across 6 well-known Bucharest driving-school & exam zones,
 * tailored by difficulty, target duration, and selected driving skills.
 */
@Service
public class RouteGeneratorService {

    private final PracticeRouteRepository routeRepository;
    private final ObjectMapper objectMapper;

    public static final List<String> BUCHAREST_ZONES = List.of(
            "Pipera (DRPCIV Exam HQ)",
            "Piata Victoriei & Arcul de Triumf",
            "Piata Unirii & Alba Iulia",
            "Drumul Taberei & Cotroceni",
            "Titan & Parcul IOR",
            "Militari & Lujerului"
    );

    public static final List<String> AVAILABLE_SKILLS = List.of(
            "Roundabouts",
            "Parking Maneuvers",
            "Tram & Bus Lanes",
            "Heavy Intersections",
            "Right-Hand Priority"
    );

    private static final Map<String, List<RouteCheckpoint>> ZONE_CHECKPOINTS = new LinkedHashMap<>();

    static {
        ZONE_CHECKPOINTS.put("Pipera (DRPCIV Exam HQ)", List.of(
                new RouteCheckpoint("DRPCIV Bucuresti (Sos. Pipera 49)", 44.4822, 26.1105, "Exam Start",
                        "Official DRPCIV start point: adjust seat & mirrors, check blind spot, signal smoothly before exiting."),
                new RouteCheckpoint("Pasaj Pipera / Fabrica de Glucoza", 44.4864, 26.1168, "Heavy Intersections",
                        "Watch lane markings closely and avoid blocking the intersection box during peak traffic."),
                new RouteCheckpoint("Bd. Dimitrie Pompeiu Roundabout", 44.4819, 26.1225, "Roundabouts",
                        "Yield to circulating vehicles and Tram 16/36 tracks; signal right clearly before exiting."),
                new RouteCheckpoint("Metrou Aurel Vlaicu / Barbu Vacarescu", 44.4793, 26.1011, "Tram & Bus Lanes",
                        "Respect tram crossings and pedestrian crosswalks near the metro entrance (max 30 km/h if crowded)."),
                new RouteCheckpoint("Str. Nicolae Caramfil (Parking Zone)", 44.4810, 26.0928, "Parking Maneuvers",
                        "Ideal side-street section for parallel or perpendicular reverse parking with mirror checks."),
                new RouteCheckpoint("Sos. Nordului / Parcul Herastrau", 44.4765, 26.0894, "Right-Hand Priority",
                        "Watch for pedestrians near park entrances and apply right-hand priority on unmarked side streets."),
                new RouteCheckpoint("Piata Charles de Gaulle", 44.4660, 26.0865, "Roundabouts",
                        "Large multi-lane Bucharest roundabout: choose your lane early and check right-side mirrors when exiting.")
        ));

        ZONE_CHECKPOINTS.put("Piata Victoriei & Arcul de Triumf", List.of(
                new RouteCheckpoint("Piata Victoriei", 44.4522, 26.0862, "Heavy Intersections",
                        "Complex multi-lane Bucharest hub: stay strictly within guide lines and anticipate merging traffic."),
                new RouteCheckpoint("Bd. Kiseleff (Lane & Parking Drill)", 44.4601, 26.0835, "Parking Maneuvers",
                        "Wide avenue ideal for smooth lane changes and controlled curbside parallel parking."),
                new RouteCheckpoint("Arcul de Triumf Roundabout", 44.4672, 26.0782, "Roundabouts",
                        "Classic exam test spot: yield to vehicles already inside the ring and keep steady lane discipline."),
                new RouteCheckpoint("Piata Charles de Gaulle", 44.4660, 26.0865, "Roundabouts",
                        "Busy roundabout with pedestrian crosswalks immediately after exits — cover the brake on exit."),
                new RouteCheckpoint("Piata Presei Libere", 44.4778, 26.0713, "Heavy Intersections",
                        "High-speed boulevard merge: match traffic flow smoothly and check blind spots before lane changes."),
                new RouteCheckpoint("Piata Domenii (Tram Crossing)", 44.4619, 26.0748, "Tram & Bus Lanes",
                        "Always yield to trams in motion and watch for pedestrians crossing toward the market."),
                new RouteCheckpoint("Bd. Ion Mihalache (Side Streets)", 44.4572, 26.0793, "Right-Hand Priority",
                        "Residential streets branching off Mihalache test unmarked right-hand priority (prioritate de dreapta).")
        ));

        ZONE_CHECKPOINTS.put("Piata Unirii & Alba Iulia", List.of(
                new RouteCheckpoint("Piata Unirii", 44.4268, 26.1025, "Heavy Intersections",
                        "One of Bucharest's busiest hubs: watch dedicated bus lanes and multi-phase traffic lights."),
                new RouteCheckpoint("Bd. Unirii (Fountains)", 44.4267, 26.1128, "Heavy Intersections",
                        "Maintain safe following distance and practice smooth progressive braking at crosswalks."),
                new RouteCheckpoint("Piata Alba Iulia Roundabout", 44.4264, 26.1243, "Roundabouts",
                        "Multi-lane roundabout with heavy traffic: yield completely before entry and signal your exit."),
                new RouteCheckpoint("Bd. Decebal (Parking Zone)", 44.4292, 26.1315, "Parking Maneuvers",
                        "Practice tight curbside parking maneuvers without blocking bike/bus lanes or driveways."),
                new RouteCheckpoint("Piata Muncii", 44.4320, 26.1387, "Tram & Bus Lanes",
                        "Complex junction with tram tracks and underpass approaches — read overhead lane signs early."),
                new RouteCheckpoint("Piata Rosetti", 44.4359, 26.1088, "Right-Hand Priority",
                        "Historic center streets with narrow lanes, parked cars, and right-hand priority intersections."),
                new RouteCheckpoint("Piata Universitatii", 44.4355, 26.1025, "Tram & Bus Lanes",
                        "Respect bus lanes and high pedestrian density around university crosswalks.")
        ));

        ZONE_CHECKPOINTS.put("Drumul Taberei & Cotroceni", List.of(
                new RouteCheckpoint("Parcul Drumul Taberei (Moghioros)", 44.4207, 26.0345, "Exam Start",
                        "Popular West Bucharest lesson starting point: smooth clutch control and mirror check on departure."),
                new RouteCheckpoint("Str. Valea Ialomitei (Quiet Loop)", 44.4158, 26.0260, "Right-Hand Priority",
                        "Calm neighborhood loop ideal for beginners practicing right-hand priority and 90-degree turns."),
                new RouteCheckpoint("Plaza Romania / Bd. Timisoara", 44.4284, 26.0347, "Tram & Bus Lanes",
                        "Watch Tram 41 separated tracks and yield carefully when turning across pedestrian crossings."),
                new RouteCheckpoint("Favorit / Bd. Drumul Taberei", 44.4243, 26.0467, "Parking Maneuvers",
                        "Great boulevard pocket bays for perpendicular & reverse bay parking drills."),
                new RouteCheckpoint("AFI Cotroceni Intersection", 44.4307, 26.0522, "Heavy Intersections",
                        "High-volume intersection: stay alert for sudden lane changers and pedestrians exiting the mall."),
                new RouteCheckpoint("Piata Razoare", 44.4272, 26.0604, "Roundabouts",
                        "Multi-branch junction demanding early lane selection and strict yield discipline."),
                new RouteCheckpoint("Academia Militara", 44.4318, 26.0637, "Heavy Intersections",
                        "Slope/hill-start practice opportunity on Eroilor/Cotroceni incline — prevent rollback.")
        ));

        ZONE_CHECKPOINTS.put("Titan & Parcul IOR", List.of(
                new RouteCheckpoint("Metrou Titan / Parcul IOR", 44.4254, 26.1618, "Exam Start",
                        "Classic East Bucharest driving school hub — watch pedestrians crossing toward Park IOR."),
                new RouteCheckpoint("Str. Constantin Brancusi", 44.4278, 26.1545, "Right-Hand Priority",
                        "Calm streets great for practicing unmarked intersections and smooth speed modulation."),
                new RouteCheckpoint("Piata Baba Novac Roundabout", 44.4248, 26.1462, "Roundabouts",
                        "Frequent driving-lesson roundabout: enter cleanly in the right lane for first exit, yield to inner ring."),
                new RouteCheckpoint("Bd. Liviu Rebreanu (Parking Bays)", 44.4215, 26.1684, "Parking Maneuvers",
                        "Dedicated bays along the park side — ideal for parallel & 45-degree parking practice."),
                new RouteCheckpoint("Bd. Nicolae Grigorescu", 44.4193, 26.1597, "Heavy Intersections",
                        "Wide multi-lane boulevard for practicing mirror-signal-maneuver lane changes."),
                new RouteCheckpoint("Piata Ramnicu Sarat", 44.4191, 26.1489, "Tram & Bus Lanes",
                        "Intersection with tram lines — keep tramway clear and check both directions before crossing."),
                new RouteCheckpoint("Metrou Dristor", 44.4195, 26.1404, "Heavy Intersections",
                        "Busy exam-style intersection testing timing, traffic-light anticipation, and lane discipline.")
        ));

        ZONE_CHECKPOINTS.put("Militari & Lujerului", List.of(
                new RouteCheckpoint("Pasaj Lujerului", 44.4342, 26.0344, "Tram & Bus Lanes",
                        "High-intensity Bucharest junction with Tram 41 and heavy merging traffic — stay calm and decisive."),
                new RouteCheckpoint("Bd. Iuliu Maniu / Metrou Gorjului", 44.4342, 26.0218, "Heavy Intersections",
                        "Dense traffic corridor: keep safe braking distance and watch buses pulling out of stops."),
                new RouteCheckpoint("Str. Apusului (Parking & Side Streets)", 44.4388, 26.0170, "Parking Maneuvers",
                        "Tight urban residential streets perfect for parallel parking and narrow-gap judgement."),
                new RouteCheckpoint("Metrou Pacii / Valea Cascadelor", 44.4337, 26.0048, "Roundabouts",
                        "Outer-ring turnaround zone with heavy commercial vehicles — keep extra blind-spot clearance."),
                new RouteCheckpoint("Bd. Uverturii", 44.4408, 26.0315, "Right-Hand Priority",
                        "Frequent pedestrian crossings and side-street entries requiring constant visual scanning."),
                new RouteCheckpoint("Metrou Politehnica", 44.4354, 26.0558, "Heavy Intersections",
                        "Multi-lane boulevard transitions toward Leu — signal 50m early in localities."),
                new RouteCheckpoint("Piata Leu", 44.4341, 26.0609, "Heavy Intersections",
                        "Major traffic light intersection: yield to oncoming traffic on left turns.")
        ));
    }

    public RouteGeneratorService(PracticeRouteRepository routeRepository, ObjectMapper objectMapper) {
        this.routeRepository = routeRepository;
        this.objectMapper = objectMapper;
    }

    public List<String> getBucharestZones() {
        return BUCHAREST_ZONES;
    }

    public List<String> getAvailableSkills() {
        return AVAILABLE_SKILLS;
    }

    public List<PracticeRoute> getRoutesForUser(Integer userId, boolean isInstructorOrAdmin) {
        List<PracticeRoute> routes = isInstructorOrAdmin
                ? routeRepository.findAll()
                : routeRepository.findVisibleForUser(userId);
        routes.forEach(this::hydrateCheckpoints);
        return routes;
    }

    public PracticeRoute getRouteById(Integer routeId) {
        PracticeRoute route = routeRepository.findById(routeId);
        if (route != null) {
            hydrateCheckpoints(route);
        }
        return route;
    }

    @Transactional
    public PracticeRoute generateAndSaveBucharestRoute(String startZone,
                                                       String difficulty,
                                                       int durationMinutes,
                                                       List<String> focusSkills,
                                                       String createdByRole,
                                                       Integer createdByUserId,
                                                       boolean markRecommended) {
        String resolvedZone = ZONE_CHECKPOINTS.containsKey(startZone)
                ? startZone
                : BUCHAREST_ZONES.getFirst();

        String resolvedDifficulty = switch (difficulty != null ? difficulty : "Intermediate") {
            case "Beginner", "Exam Simulation" -> difficulty;
            default -> "Intermediate";
        };

        int resolvedMinutes = Math.max(30, Math.min(90, durationMinutes));
        int targetCheckpoints = resolvedMinutes <= 35 ? 4 : (resolvedMinutes <= 65 ? 5 : 7);

        List<RouteCheckpoint> pool = new ArrayList<>(ZONE_CHECKPOINTS.get(resolvedZone));
        RouteCheckpoint startPoint = pool.getFirst();
        List<RouteCheckpoint> candidates = new ArrayList<>(pool.subList(1, pool.size()));

        Set<String> requestedSkills = focusSkills != null ? new HashSet<>(focusSkills) : Set.of();

        // Score candidates by matching requested skills and difficulty profile
        candidates.sort((a, b) -> {
            int scoreB = scoreCheckpoint(b, resolvedDifficulty, requestedSkills);
            int scoreA = scoreCheckpoint(a, resolvedDifficulty, requestedSkills);
            return Integer.compare(scoreB, scoreA);
        });

        List<RouteCheckpoint> chosen = new ArrayList<>();
        chosen.add(startPoint);
        for (RouteCheckpoint cp : candidates) {
            if (chosen.size() >= targetCheckpoints) break;
            chosen.add(cp);
        }

        // Order geographically (nearest-neighbor loop from start) so the path flows naturally on the map
        List<RouteCheckpoint> ordered = orderNearestNeighbor(chosen);

        // Close loop back to start for Exam Simulation or 90-min routes
        double totalKm = estimateRoadDistanceKm(ordered, "Exam Simulation".equals(resolvedDifficulty));
        String skillsLabel = requestedSkills.isEmpty()
                ? ordered.stream().map(RouteCheckpoint::getSkill).distinct().limit(3).reduce((a, b) -> a + ", " + b).orElse("City Driving")
                : String.join(", ", requestedSkills);

        String shortZone = resolvedZone.contains("(") ? resolvedZone.substring(0, resolvedZone.indexOf("(")).trim() : resolvedZone;
        String routeName = "Bucharest " + resolvedDifficulty + " — " + shortZone + " (" + resolvedMinutes + " min)";
        String tips = buildExaminerTips(resolvedZone, resolvedDifficulty, requestedSkills);

        PracticeRoute route = new PracticeRoute();
        route.setRouteName(routeName);
        route.setCity("Bucharest");
        route.setStartZone(resolvedZone);
        route.setDifficulty(resolvedDifficulty);
        route.setEstimatedMinutes(resolvedMinutes);
        route.setDistanceKm(BigDecimal.valueOf(totalKm).setScale(1, RoundingMode.HALF_UP));
        route.setFocusSkills(skillsLabel);
        route.setTips(tips);
        route.setCreatedByRole(createdByRole);
        route.setCreatedByUserId(createdByUserId);
        route.setIsRecommended(markRecommended && ("INSTRUCTOR".equals(createdByRole) || "ADMIN".equals(createdByRole)));
        route.setCheckpoints(ordered);
        route.setCheckpointsJson(serializeCheckpoints(ordered));

        Integer id = routeRepository.save(route);
        route.setRouteId(id);
        return route;
    }

    @Transactional
    public void deleteRoute(Integer routeId, Integer userId, String role) {
        PracticeRoute route = routeRepository.findById(routeId);
        if (route == null) {
            throw new IllegalArgumentException("Route not found.");
        }
        boolean isOwner = userId != null && userId.equals(route.getCreatedByUserId());
        boolean isPrivileged = "INSTRUCTOR".equals(role) || "ADMIN".equals(role);
        if (!isOwner && !isPrivileged) {
            throw new IllegalArgumentException("You can only delete routes that you created.");
        }
        routeRepository.delete(routeId);
    }

    private int scoreCheckpoint(RouteCheckpoint cp, String difficulty, Set<String> requestedSkills) {
        int score = 0;
        if (requestedSkills.contains(cp.getSkill())) {
            score += 10;
        }
        if ("Beginner".equals(difficulty)) {
            if ("Right-Hand Priority".equals(cp.getSkill()) || "Parking Maneuvers".equals(cp.getSkill())) score += 5;
            if ("Heavy Intersections".equals(cp.getSkill())) score -= 2;
        } else if ("Exam Simulation".equals(difficulty)) {
            if ("Roundabouts".equals(cp.getSkill()) || "Heavy Intersections".equals(cp.getSkill()) || "Tram & Bus Lanes".equals(cp.getSkill())) {
                score += 5;
            }
        } else {
            if ("Parking Maneuvers".equals(cp.getSkill()) || "Roundabouts".equals(cp.getSkill())) score += 3;
        }
        return score;
    }

    private List<RouteCheckpoint> orderNearestNeighbor(List<RouteCheckpoint> points) {
        if (points.size() <= 2) return points;
        List<RouteCheckpoint> remaining = new ArrayList<>(points);
        List<RouteCheckpoint> ordered = new ArrayList<>();
        RouteCheckpoint current = remaining.removeFirst();
        ordered.add(current);

        while (!remaining.isEmpty()) {
            RouteCheckpoint curr = current;
            RouteCheckpoint nearest = remaining.stream()
                    .min(Comparator.comparingDouble(p -> haversineKm(curr.getLat(), curr.getLng(), p.getLat(), p.getLng())))
                    .orElse(remaining.getFirst());
            remaining.remove(nearest);
            ordered.add(nearest);
            current = nearest;
        }
        return ordered;
    }

    private double estimateRoadDistanceKm(List<RouteCheckpoint> points, boolean returnLoop) {
        double straightKm = 0.0;
        for (int i = 0; i < points.size() - 1; i++) {
            straightKm += haversineKm(points.get(i).getLat(), points.get(i).getLng(),
                    points.get(i + 1).getLat(), points.get(i + 1).getLng());
        }
        if (returnLoop && points.size() > 2) {
            straightKm += haversineKm(points.getLast().getLat(), points.getLast().getLng(),
                    points.getFirst().getLat(), points.getFirst().getLng());
        }
        // Apply Bucharest urban road-detour factor (~1.38x straight-line distance)
        return Math.max(3.2, straightKm * 1.38);
    }

    private double haversineKm(double lat1, double lon1, double lat2, double lon2) {
        double r = 6371.0;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return r * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }

    private String buildExaminerTips(String zone, String difficulty, Set<String> skills) {
        StringBuilder sb = new StringBuilder();
        if ("Exam Simulation".equals(difficulty)) {
            sb.append("DRPCIV Bucharest Exam Tip: Keep both hands on the wheel, signal 50m early, and never block tram tracks or pedestrian crossings. ");
        } else if ("Beginner".equals(difficulty)) {
            sb.append("Beginner Tip: Focus on smooth clutch control, mirror checks every 8-10 seconds, and maintaining a calm 30-40 km/h pace through side streets. ");
        } else {
            sb.append("Intermediate Tip: Anticipate Bucharest traffic lights early, select your lane well before major junctions, and check right mirrors for cyclists/scooters. ");
        }
        if (zone.contains("Pipera")) {
            sb.append("Watch closely for peak-hour traffic near Sos. Pipera & Aurel Vlaicu crosswalks.");
        } else if (skills.contains("Roundabouts")) {
            sb.append("In multi-lane roundabouts, yield to all circulating lanes and signal right before exiting.");
        } else {
            sb.append("Always give way to pedestrians waiting at unmarked corners or crosswalks.");
        }
        return sb.toString();
    }

    public String serializeCheckpoints(List<RouteCheckpoint> checkpoints) {
        try {
            return objectMapper.writeValueAsString(checkpoints);
        } catch (Exception e) {
            return "[]";
        }
    }

    public void hydrateCheckpoints(PracticeRoute route) {
        if (route.getCheckpointsJson() == null || route.getCheckpointsJson().isBlank()) {
            route.setCheckpoints(new ArrayList<>());
            return;
        }
        try {
            List<RouteCheckpoint> parsed = objectMapper.readValue(
                    route.getCheckpointsJson(), new TypeReference<List<RouteCheckpoint>>() {});
            route.setCheckpoints(parsed);
        } catch (Exception e) {
            route.setCheckpoints(new ArrayList<>());
        }
    }
}
