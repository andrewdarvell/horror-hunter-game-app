package ru.darvell.game.hhg.domain.scene;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.function.DoubleSupplier;
import lombok.Value;
import ru.darvell.game.hhg.domain.actor.CreaturePatrolState;
import ru.darvell.game.hhg.domain.actor.HunterState;
import ru.darvell.game.hhg.domain.combat.outcome.OutcomeTable;
import ru.darvell.game.hhg.domain.combat.outcome.WeightedOutcomeResolver;
import ru.darvell.game.hhg.domain.tactical.CellCoordinates;
import ru.darvell.game.hhg.domain.tactical.Facing;
import ru.darvell.game.hhg.domain.tactical.SpearClashConfig;
import ru.darvell.game.hhg.domain.tactical.SpearCombatProfile.Consequence;
import ru.darvell.game.hhg.domain.tactical.SpearClashState.Result;
import ru.darvell.game.hhg.domain.tactical.TacticalGrid;
import ru.darvell.game.hhg.domain.world.WorldGeometry;
import ru.darvell.game.hhg.domain.world.WorldPosition;

import static ru.darvell.game.hhg.domain.tactical.SpearClashConfig.HALF_ANGLE_DEGREES;
import static ru.darvell.game.hhg.domain.tactical.SpearClashState.Result.*;

/** Geometry and consequences of a wolf leap. The scene owns the clock and the commit. */
final class SpearClash {
    enum FirstContact { NONE, STATIC_OBSTACLE, READY_SPEAR, HUNTER_BODY }

    @Value
    static class LeapContactContext {
        FirstContact first;
        WorldPosition point;
        boolean activeAttack;
    }

    @Value
    static class Plan {
        WorldPosition start;
        WorldPosition target;
        CellCoordinates targetCell;
        CellCoordinates contact;
        Facing lane;
        boolean lunge;
    }

    @Value
    static class Impact {
        Result result;
        List<WorldPosition> path;
        int contactIndex;
        int hunterDamage;
        int wolfDamage;
        long hunterRecovery;
        long wolfRecovery;
    }

    private final SpearClashConfig config;
    private final TacticalGrid grid;
    private final WorldGeometry geometry;

    SpearClash(TacticalGrid grid, WorldGeometry geometry) {
        this(grid, geometry, new SpearClashConfig(Facing.E, 0));
    }

    SpearClash(TacticalGrid grid, WorldGeometry geometry,
               SpearClashConfig config) {
        this.config = config;
        this.grid = grid;
        this.geometry = geometry;
    }

    Plan plan(WorldPosition hunter, WorldPosition wolf) {
        CellCoordinates home = grid.worldToCell(hunter);
        CellCoordinates start = grid.worldToCell(wolf);
        long dx = (long) start.getX() - home.getX();
        long dy = (long) start.getY() - home.getY();
        long steps = Math.max(Math.abs(dx), Math.abs(dy));
        if (steps < 1 || steps > 3 || (dx != 0 && dy != 0 && Math.abs(dx) != Math.abs(dy))
            || !hunter.equals(grid.cellToWorldCenter(home)) || !wolf.equals(grid.cellToWorldCenter(start))) {
            return null;
        }
        Facing lane = Facing.along(Long.signum(dx), Long.signum(dy));
        if (steps == 1) return new Plan(wolf, hunter, home, start, lane, true);
        double laneLength = Math.hypot(lane.getDx(), lane.getDy());
        int contactSteps = Math.min((int) steps - 1, (int) (config.getMaxReachCells() / laneLength));
        if (contactSteps == 0) return null;
        CellCoordinates contact = shift(home, lane.getDx() * contactSteps, lane.getDy() * contactSteps);
        return new Plan(wolf, hunter, home, contact, lane, false);
    }

    boolean canLaunch(Plan plan, HunterState hunter, CreaturePatrolState wolf, Facing facing, boolean braced) {
        if (plan == null || !plan.start.equals(wolf.getPosition()) || !plan.target.equals(hunter.getPosition())) return false;
        List<WorldPosition> approach = route(Collections.singletonList(plan.start), hunter, wolf, plan.contact);
        if (approach == null || !geometry.hasLineOfSight(plan.target, last(approach))) return false;
        if (braced && !plan.lunge && inSector(facing, plan.lane)) return true;
        List<WorldPosition> close = route(approach, hunter, wolf, near(plan));
        return close != null && geometry.hasLineOfSight(plan.target, last(close));
    }

    WorldPosition stepTarget(HunterState hunter, CreaturePatrolState wolf, Facing facing, boolean flank) {
        WorldPosition start = wolf.getPosition();
        WorldPosition target = hunter.getPosition();
        if (flank && !facesPosition(facing, target, start)) return null;
        CellCoordinates from = grid.worldToCell(start);
        WorldPosition chosen = null;
        double best = distance(start, target);
        for (Facing direction : Facing.values()) {
            CellCoordinates cell = shift(from, direction.getDx(), direction.getDy());
            List<WorldPosition> path = route(Collections.singletonList(start), hunter, wolf, cell);
            if (path == null) continue;
            WorldPosition end = last(path);
            if (flank) {
                Plan leap = plan(target, end);
                if (leap != null && !leap.lunge && !inSector(facing, leap.lane)
                    && canLaunch(leap, hunter, wolf.withTacticalPosition(end), facing, false)) return end;
            } else {
                double distance = distance(end, target);
                if (distance < best) {
                    best = distance;
                    chosen = end;
                }
            }
        }
        return chosen;
    }

    boolean canStep(WorldPosition from, WorldPosition target, HunterState hunter, CreaturePatrolState wolf) {
        return from.equals(wolf.getPosition()) && route(Collections.singletonList(from), hunter, wolf,
            grid.worldToCell(target)) != null;
    }

    boolean guardedApproach(WorldPosition from, WorldPosition target, HunterState hunter, Facing facing) {
        CellCoordinates home = grid.worldToCell(hunter.getPosition());
        CellCoordinates start = grid.worldToCell(from);
        CellCoordinates end = grid.worldToCell(target);
        long startDistance = Math.max(Math.abs((long) start.getX() - home.getX()),
            Math.abs((long) start.getY() - home.getY()));
        long endDistance = Math.max(Math.abs((long) end.getX() - home.getX()),
            Math.abs((long) end.getY() - home.getY()));
        return startDistance > 1 && endDistance == 1
            && facesPosition(facing, hunter.getPosition(), from)
            && facesPosition(facing, hunter.getPosition(), target)
            && geometry.hasLineOfSight(hunter.getPosition(), target);
    }

    boolean inSector(Facing facing, Facing lane) {
        return facing.stepsTo(lane) < 2 && facing.stepsTo(lane) * 45 <= config.getHalfAngleDegrees();
    }

    static boolean covers(Facing facing, Facing lane) {
        return facing.stepsTo(lane) * 45 <= HALF_ANGLE_DEGREES;
    }

    private boolean facesPosition(Facing facing, WorldPosition from, WorldPosition to) {
        double dx = to.getX() - from.getX();
        double dy = to.getY() - from.getY();
        double dot = facing.getDx() * dx + facing.getDy() * dy;
        return dot > 0 && dot + 1e-12 >= Math.hypot(facing.getDx(), facing.getDy())
            * Math.hypot(dx, dy) * Math.cos(Math.toRadians(config.getHalfAngleDegrees()));
    }

    private static double distance(WorldPosition a, WorldPosition b) {
        return Math.hypot(a.getX() - b.getX(), a.getY() - b.getY());
    }

    private static CellCoordinates near(Plan plan) {
        return shift(plan.targetCell, plan.lane.getDx(), plan.lane.getDy());
    }

    Impact resolve(Plan plan, HunterState hunter, CreaturePatrolState wolf, Facing facing, boolean braced,
                   OutcomeTable weights, DoubleSupplier random) {
        return resolve(plan, hunter, wolf, facing, braced, false, weights, random);
    }

    Impact resolve(Plan plan, HunterState hunter, CreaturePatrolState wolf, Facing facing, boolean braced,
                   boolean activeAttack, OutcomeTable weights, DoubleSupplier random) {
        WorldPosition start = wolf.getPosition();
        if (!start.equals(plan.start)) return stopped(BLOCKED, start, 0);
        if (plan.lunge) {
            boolean hit = hunter.getPosition().equals(plan.target) && geometry.hasLineOfSight(start, plan.target);
            return unprotected(hit, Collections.singletonList(start));
        }
        if (config.getProfile().isV2()) {
            LeapContactContext first = firstContact(plan, hunter, wolf, facing, braced, activeAttack);
            if (first.first == FirstContact.STATIC_OBSTACLE) return stopped(BLOCKED, start, 0);
            if (first.first == FirstContact.HUNTER_BODY) {
                List<WorldPosition> rebound = contactRebound(start, first.point, hunter, wolf);
                Result result = activeAttack
                    ? Result.valueOf(WeightedOutcomeResolver.resolve(config.getProfile().getInterceptionWeights(), random))
                    : UNPROTECTED_BODY_CONTACT;
                return impact(result, rebound, 1);
            }
        }
        List<WorldPosition> approach = route(Collections.singletonList(start), hunter, wolf, plan.contact);
        if (approach == null) return stopped(BLOCKED, start, 0);

        Facing lane = plan.lane;
        CellCoordinates near = near(plan);
        List<WorldPosition> close = route(approach, hunter, wolf, near);
        boolean targetPresent = hunter.getPosition().equals(plan.target);
        WorldPosition contact = last(approach);
        double reach = Math.hypot((long) plan.contact.getX() - plan.targetCell.getX(),
            (long) plan.contact.getY() - plan.targetCell.getY());
        if (!braced || !targetPresent || !inSector(facing, lane)
            || reach < config.getMinReachCells() || !geometry.hasLineOfSight(plan.target, contact)) {
            if (close == null) return stopped(BLOCKED, start, 0);
            boolean hit = targetPresent && geometry.hasLineOfSight(last(close), hunter.getPosition());
            return unprotected(hit, close);
        }

        EnumMap<Result, Impact> legal = new EnumMap<>(Result.class);
        List<WorldPosition> otherBypass = null;
        List<WorldPosition> rebound = route(approach, hunter, wolf,
            shift(plan.contact, lane.getDx(), lane.getDy()));
        if (rebound != null) legal.put(REPELLED, impact(REPELLED, rebound, approach.size() - 1));
        if (close != null) {
            legal.put(BROKE_THROUGH, impact(BROKE_THROUGH, close, approach.size() - 1));
            List<WorldPosition> bypass = bypass(plan, near, facing, close, hunter, wolf, 1);
            if (config.getProfile().isV2()) {
                otherBypass = bypass(plan, near, facing, close, hunter, wolf, -1);
                if (bypass == null) {
                    bypass = otherBypass;
                    otherBypass = null;
                }
            } else if (bypass == null) {
                bypass = bypass(plan, near, facing, close, hunter, wolf, -1);
            }
            if (bypass != null) legal.put(GRAZED_PAST, impact(GRAZED_PAST, bypass, approach.size() - 1));
        }

        OutcomeTable allowed = weights.filter(id -> legal.containsKey(Result.valueOf(id)));
        if (allowed.getOutcomes().stream().noneMatch(outcome -> outcome.getWeight() > 0)) {
            return impact(STOPPED, approach, approach.size() - 1);
        }
        Result selected = Result.valueOf(WeightedOutcomeResolver.resolve(allowed, random));
        if (selected == GRAZED_PAST && otherBypass != null) {
            double sideSample = random.getAsDouble();
            if (!Double.isFinite(sideSample) || sideSample < 0 || sideSample >= 1) {
                throw new IllegalArgumentException("Random sample must be in [0, 1)");
            }
            if (sideSample >= .5) return impact(GRAZED_PAST, otherBypass, approach.size() - 1);
        }
        return legal.get(selected);
    }

    private LeapContactContext firstContact(Plan plan, HunterState hunter, CreaturePatrolState wolf,
                                            Facing facing, boolean braced, boolean activeAttack) {
        WorldPosition start = plan.start;
        WorldPosition contact = grid.cellToWorldCenter(plan.contact);
        double reach = Math.hypot((long) plan.contact.getX() - plan.targetCell.getX(),
            (long) plan.contact.getY() - plan.targetCell.getY());
        boolean readySpear = braced && hunter.getPosition().equals(plan.target)
            && inSector(facing, plan.lane) && reach >= config.getMinReachCells()
            && geometry.hasLineOfSight(plan.target, contact);
        CellCoordinates cell = grid.worldToCell(start);
        CellCoordinates end = near(plan);
        WorldPosition from = start;
        while (!cell.equals(end)) {
            cell = shift(cell, -plan.lane.getDx(), -plan.lane.getDy());
            if (cell == null) throw new IllegalStateException("Invalid leap segment");
            WorldPosition to = grid.cellToWorldCenter(cell);
            if (!geometry.isCirclePathValid(from, to, wolf.getRadius())) {
                return new LeapContactContext(FirstContact.STATIC_OBSTACLE, null, activeAttack);
            }
            if (readySpear && cell.equals(plan.contact)
                && route(Collections.singletonList(start), hunter, wolf, plan.contact) != null) {
                return new LeapContactContext(FirstContact.READY_SPEAR, contact, activeAttack);
            }
            if (!hunter.isDefeated() && bodyTouches(from, to, hunter.getPosition(),
                wolf.getRadius() + hunter.getRadius())) {
                double fraction = firstBodyFraction(from, to, hunter.getPosition(),
                    wolf.getRadius() + hunter.getRadius());
                WorldPosition point = safeContact(from, to, fraction, hunter, wolf);
                return new LeapContactContext(FirstContact.HUNTER_BODY, point, activeAttack);
            }
            from = to;
        }
        return new LeapContactContext(FirstContact.NONE, null, activeAttack);
    }

    boolean bodyFirst(Plan plan, HunterState hunter, CreaturePatrolState wolf, Facing facing, boolean braced) {
        return config.getProfile().isV2() && plan != null && !plan.isLunge()
            && firstContact(plan, hunter, wolf, facing, braced, true).getFirst() == FirstContact.HUNTER_BODY;
    }

    private static boolean bodyTouches(WorldPosition from, WorldPosition to,
                                       WorldPosition body, double radius) {
        double dx = to.getX() - from.getX();
        double dy = to.getY() - from.getY();
        double lengthSquared = dx * dx + dy * dy;
        double projection = lengthSquared == 0 ? 0 : Math.max(0, Math.min(1,
            ((body.getX() - from.getX()) * dx + (body.getY() - from.getY()) * dy) / lengthSquared));
        return Math.hypot(from.getX() + dx * projection - body.getX(),
            from.getY() + dy * projection - body.getY()) <= radius;
    }

    private static double firstBodyFraction(WorldPosition from, WorldPosition to,
                                            WorldPosition body, double radius) {
        double dx = to.getX() - from.getX();
        double dy = to.getY() - from.getY();
        double bx = from.getX() - body.getX();
        double by = from.getY() - body.getY();
        double a = dx * dx + dy * dy;
        if (a == 0) return Double.POSITIVE_INFINITY;
        double c = bx * bx + by * by - radius * radius;
        if (c < 0) throw new IllegalStateException("Leap begins inside hunter body");
        double projection = -(bx * dx + by * dy) / a;
        if (projection < 0) return Double.POSITIVE_INFINITY;
        double normal = Math.hypot(bx + dx * projection, by + dy * projection);
        if (normal > radius) return Double.POSITIVE_INFINITY;
        double root = projection - Math.sqrt((radius - normal) * (radius + normal) / a);
        return root >= 0 ? root : Double.POSITIVE_INFINITY;
    }

    private static WorldPosition interpolate(WorldPosition from, WorldPosition to, double fraction) {
        return new WorldPosition(from.getX() + (to.getX() - from.getX()) * fraction,
            from.getY() + (to.getY() - from.getY()) * fraction);
    }

    private WorldPosition safeContact(WorldPosition from, WorldPosition to, double fraction,
                                      HunterState hunter, CreaturePatrolState wolf) {
        double candidate = fraction;
        for (int i = 0; i < 128; i++) {
            WorldPosition point = interpolate(from, to, candidate);
            if (geometry.isCirclePathValid(from, point, wolf.getRadius(),
                hunter.getPosition(), hunter.getRadius())) return point;
            double dx = to.getX() - from.getX();
            double dy = to.getY() - from.getY();
            double step = Math.ulp(candidate);
            if (dx != 0) step = Math.max(step, Math.ulp(point.getX()) / Math.abs(dx));
            if (dy != 0) step = Math.max(step, Math.ulp(point.getY()) / Math.abs(dy));
            candidate = Math.nextAfter(Math.max(0, candidate - step), 0);
        }
        throw new IllegalStateException("Cannot represent a safe leap contact");
    }

    private List<WorldPosition> contactRebound(WorldPosition start, WorldPosition point,
                                               HunterState hunter, CreaturePatrolState wolf) {
        if (!geometry.isCirclePathValid(start, point, wolf.getRadius(), hunter.getPosition(), hunter.getRadius())
            || !geometry.isCirclePathValid(point, start, wolf.getRadius(), hunter.getPosition(), hunter.getRadius())
            || !geometry.isCirclePositionValid(start, wolf.getRadius())
            || grid.worldToCell(start).equals(grid.worldToCell(hunter.getPosition()))) {
            throw new IllegalStateException("Invalid leap contact rebound");
        }
        List<WorldPosition> path = new ArrayList<>();
        path.add(start);
        path.add(point);
        path.add(start);
        return Collections.unmodifiableList(path);
    }

    private List<WorldPosition> bypass(Plan plan, CellCoordinates near, Facing facing,
            List<WorldPosition> close, HunterState hunter, CreaturePatrolState wolf, int side) {
        int dx = plan.lane.getDx();
        int dy = plan.lane.getDy();
        int px = -dy * side;
        int py = dx * side;
        int endX = config.getProfile().isV2() ? Integer.signum(-dx + px) : -dx + px;
        int endY = config.getProfile().isV2() ? Integer.signum(-dy + py) : -dy + py;
        if (endX * dx + endY * dy >= 0) return null;
        if (endX * facing.getDx() + endY * facing.getDy() >= 0) return null;
        return route(close, hunter, wolf, shift(near, px, py), shift(plan.targetCell, px, py),
            shift(plan.targetCell, endX, endY));
    }

    private List<WorldPosition> route(List<WorldPosition> prefix, HunterState hunter, CreaturePatrolState wolf,
                                      CellCoordinates... cells) {
        ArrayList<WorldPosition> path = new ArrayList<>(prefix);
        WorldPosition body = hunter.getPosition();
        CellCoordinates occupied = grid.worldToCell(body);
        // Nodes are cell centers. The only non-axis segments are diagonal lattice steps or
        // collinear multiples of those steps, so occupied interiors occur on that same line.
        for (CellCoordinates cell : cells) {
            if (cell == null) return null;
            WorldPosition next = grid.cellToWorldCenter(cell);
            if (!Double.isFinite(next.getX()) || !Double.isFinite(next.getY())
                || !cell.equals(grid.worldToCell(next))) return null;
            WorldPosition previous = last(path);
            if (!Double.isFinite(Math.hypot(next.getX() - previous.getX(), next.getY() - previous.getY()))
                || throughCell(grid.worldToCell(previous), cell, occupied)
                || !geometry.isCirclePathValid(previous, next, wolf.getRadius(), body, hunter.getRadius())) {
                return null;
            }
            if (!next.equals(previous)) path.add(next);
        }
        return Collections.unmodifiableList(path);
    }

    private static boolean throughCell(CellCoordinates from, CellCoordinates to, CellCoordinates occupied) {
        long dx = (long) to.getX() - from.getX();
        long dy = (long) to.getY() - from.getY();
        long ox = (long) occupied.getX() - from.getX();
        long oy = (long) occupied.getY() - from.getY();
        return ox >= Math.min(0, dx) && ox <= Math.max(0, dx)
            && oy >= Math.min(0, dy) && oy <= Math.max(0, dy) && dx * oy == dy * ox;
    }

    static CellCoordinates shift(CellCoordinates cell, int dx, int dy) {
        long x = (long) cell.getX() + dx;
        long y = (long) cell.getY() + dy;
        return x < Integer.MIN_VALUE || x > Integer.MAX_VALUE || y < Integer.MIN_VALUE || y > Integer.MAX_VALUE
            ? null : new CellCoordinates((int) x, (int) y);
    }

    static WorldPosition last(List<WorldPosition> path) { return path.get(path.size() - 1); }

    private Impact unprotected(boolean hit, List<WorldPosition> path) {
        return impact(hit ? HIT : MISS, path, path.size() - 1);
    }

    private Impact stopped(Result result, WorldPosition at, long hunterRecovery) {
        return impact(result, Collections.singletonList(at), 0);
    }

    private Impact impact(Result result, List<WorldPosition> path, int index) {
        Consequence effect = config.getProfile().consequence(result);
        return new Impact(result, path, index, effect.getHunterDamage(), effect.getWolfDamage(),
            effect.getHunterRecovery(), effect.getWolfRecovery());
    }

    static double sample(long seed, long cursor) {
        long bits = seed + 0x9e3779b97f4a7c15L * (cursor + 1);
        bits = (bits ^ (bits >>> 30)) * 0xbf58476d1ce4e5b9L;
        bits = (bits ^ (bits >>> 27)) * 0x94d049bb133111ebL;
        bits ^= bits >>> 31;
        return (bits >>> 11) * 0x1.0p-53;
    }
}
