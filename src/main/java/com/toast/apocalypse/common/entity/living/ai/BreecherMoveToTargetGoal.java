package com.toast.apocalypse.common.entity.living.ai;

import com.toast.apocalypse.common.entity.living.Breecher;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

/**
 * A goal for Breechers that attempts to move them towards their current target.
 * If X attempts at pathfinding fails in a row, the breecher ignites and explodes.
 */
public class BreecherMoveToTargetGoal extends Goal {
    
    /** The mob that owns this goal. */
    private final Breecher breecher;
    /** The movement speed modifier to use when moving the goal owner towards the target. */
    private final double speedMod;
    /** The count of ticks in a row that the goal owner has failed to path towards the target. */
    private int timesUnreachable;
    
    /** The initial path to the target, created when {@link #canUse()} is invoked before the goal starts ticking. */
    private Path path;
    /** The last known X-position of the target. */
    private double lastTargetX;
    /** The last known Y-position of the target. */
    private double lastTargetY;
    /** The last known Z-position of the target. */
    private double lastTargetZ;
    
    /** How many ticks are left until the current path should be recalculated. */
    private int ticksNextPathRecalc;
    /** The game time tick value for when {@link #canUse()} was last called. */
    private long lastCanUseTimestamp;
    
    /** Stores the breecher's 5 last known positions, which are recorded every 20 ticks. */
    private final List<Vec3> oldPositions = new ArrayList<>();
    /** How many ticks are left until the next time the goal owner's position is recorded. */
    private int ticksNextRecordPos;
    
    
    /**
     * Creates a new instance.
     *
     * @param breecher The Breecher mob that owns this goal.
     * @param speedMod The movement speed modifier to use when moving the
     *                 goal owner towards its target.
     */
    public BreecherMoveToTargetGoal( Breecher breecher, double speedMod ) {
        this.breecher = breecher;
        this.speedMod = speedMod;
        setFlags( EnumSet.of( Goal.Flag.MOVE, Goal.Flag.LOOK ) );
    }
    
    /** @return True if this goal can start running. */
    @Override
    public boolean canUse() {
        // noinspection resource
        final long gameTime = breecher.level().getGameTime();
        if( gameTime - lastCanUseTimestamp > 20L ) {
            lastCanUseTimestamp = gameTime;
            final LivingEntity target = breecher.getTarget();
            
            if( target == null || !target.isAlive() ) {
                return false;
            }
            else {
                path = breecher.getNavigation().createPath( target, 0 );
                return path != null;
            }
        }
        return false;
    }
    
    /** @return True if this goal has started and should continue running. */
    @Override
    public boolean canContinueToUse() {
        final LivingEntity target = breecher.getTarget();
        // Target must still exist and be alive
        if( target == null || !target.isAlive() ) {
            return false;
        }
        // Respect area restriction
        else if( !breecher.isWithinRestriction( target.blockPosition() ) ) {
            return false;
        }
        else {
            // Don't target players in creative or spectator mode
            return EntitySelector.NO_CREATIVE_OR_SPECTATOR.test( target );
        }
    }
    
    /** Called when this goal has just started running. */
    @Override
    public void start() {
        breecher.getNavigation().moveTo( path, speedMod );
        breecher.setAggressive( true );
        oldPositions.clear();
        ticksNextRecordPos = 0;
        ticksNextPathRecalc = 0;
    }
    
    /** Called when this goal stops running. */
    @Override
    public void stop() {
        LivingEntity target = breecher.getTarget();
        if( !EntitySelector.NO_CREATIVE_OR_SPECTATOR.test( target ) ) {
            breecher.setTarget( null );
        }
        breecher.setAggressive( false );
        breecher.getNavigation().stop();
    }
    
    /** @return True if this goal requires its logic to be updated every tick. */
    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }
    
    /** Called to update this goal's logic. */
    @Override
    public void tick() {
        // Update old positions every 20 ticks
        if( ++ticksNextRecordPos >= 20 ) {
            if( oldPositions.size() >= 5 ) {
                // Remove the oldest entry
                oldPositions.remove( 0 );
            }
            oldPositions.add( breecher.position() );
        }
        final LivingEntity target = breecher.getTarget();
        
        if( target != null ) {
            // Look at target
            breecher.getLookControl().setLookAt( target, 30.0F, 30.0F );
            ticksNextPathRecalc = Math.max( ticksNextPathRecalc - 1, 0 );
            double distToTarget = breecher.distanceToSqr( target.position() );
            
            if( ticksNextPathRecalc == 0 && (lastTargetX == 0.0D && lastTargetY == 0.0D && lastTargetZ == 0.0D
                    || target.distanceToSqr( lastTargetX, lastTargetY, lastTargetZ ) >= 1.0D || breecher.getRandom().nextFloat() < 0.05F) ) {
                lastTargetX = target.getX();
                lastTargetY = target.getY();
                lastTargetZ = target.getZ();
                ticksNextPathRecalc = 4 + breecher.getRandom().nextInt( 7 );
                
                if( distToTarget > 1024.0D ) {
                    ticksNextPathRecalc += 10;
                }
                else if( distToTarget > 256.0D ) {
                    ticksNextPathRecalc += 5;
                }
                // Attempt pathing to the target. If multiple attempts fail in a row
                // force the breecher to explode.
                final PathNavigation nav = breecher.getNavigation();
                final Path path = nav.createPath( target, 1 );
                
                // Move along path if path is not null
                if( path != null ) {
                    nav.moveTo( path, speedMod );
                    ticksNextPathRecalc += 15;
                }
                // Check if path is null or unreachable
                if( path == null || !path.canReach() ) {
                    if( ++timesUnreachable > 5 && recentlyMovedDist() <= 1.5 ) {
                        breecher.ignite();
                    }
                }
                else {
                    timesUnreachable = 0;
                }
                ticksNextPathRecalc = adjustedTickDelay( ticksNextPathRecalc );
            }
        }
    }
    
    /**
     * @return The distance the goal owner has moved recently by
     * iterating each position entry in the {@link #oldPositions} list.
     */
    // TODO - Look over this after work, something is not right
    private double recentlyMovedDist() {
        double dist = 0.0;
        // Need at least 2 positions to calculate a difference
        if( oldPositions.size() < 2 ) return dist;
        
        for( int i = 0; i < oldPositions.size() - 1; i++ ) {
            Vec3 first = oldPositions.get( i );
            Vec3 second = oldPositions.get( i + 1 );
            double xDiff = second.x - first.x;
            double yDiff = second.y - first.y;
            double zDiff = second.z - first.z;
            dist += Math.sqrt( xDiff * xDiff + yDiff * yDiff + zDiff * zDiff );
        }
        return dist;
    }
}
