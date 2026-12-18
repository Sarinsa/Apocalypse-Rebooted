package com.toast.apocalypse.common.core.difficulty;

import com.google.common.collect.ImmutableSet;
import com.toast.apocalypse.api.lib.ApocalypseObjects;
import com.toast.apocalypse.common.capability.CapabilityHelper;
import com.toast.apocalypse.common.core.Apocalypse;
import com.toast.apocalypse.common.core.config.ApocalypseConfig;
import com.toast.apocalypse.common.core.config.base.EventConfig;
import com.toast.apocalypse.common.core.config.util.ServerConfigHelper;
import com.toast.apocalypse.common.core.mod_event.ApocalypseEventRegistry;
import com.toast.apocalypse.common.core.mod_event.ApocalypseEventType;
import com.toast.apocalypse.common.core.mod_event.IEventPredicate;
import com.toast.apocalypse.common.core.mod_event.events.AbstractEvent;
import com.toast.apocalypse.common.item.LunarArmorItem;
import com.toast.apocalypse.common.listener.ApocalypseEventFactory;
import com.toast.apocalypse.common.network.NetworkHelper;
import com.toast.apocalypse.common.network.message.S2CSimpleClientTask;
import com.toast.apocalypse.common.triggers.ApocalypseTriggers;
import com.toast.apocalypse.common.util.References;
import fathertoast.crust.api.config.common.value.environment.EnvironmentContext;
import fathertoast.crust.api.lib.NBTHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.ServerLevelData;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import javax.annotation.Nullable;
import java.util.*;

/**
 * This class manages player difficulty and Apocalypse events
 * like the full moon siege and thunderstorm.
 */
public final class PlayerDifficultyManager {
    
    /** The NBT key for Apocalypse event data. */
    private static final String KEY_EVENT_DATA_LIST = "ApocalypseEventData";
    
    /** Number of ticks per update. */
    public static final int TICKS_PER_UPDATE = 5;
    /** Number of ticks per save. */
    public static final int TICKS_PER_SAVE = 160;
    /** Number of ticks per advancement trigger check. */
    public static final int TICKS_PER_ADV_CHECK = 200;
    
    /**
     * Used by {@link com.toast.apocalypse.common.item.LunarArmorItem} to determine
     * which attribute modifiers to use.
     */
    private int currentLunarArmorIndex = 0;
    /** Periodically changes during full moon nights. */
    private int sporadicLunarArmorIndex = 0;
    private int sporadicLunarIndexTime = 0;
    
    
    /** Time until next server tick update. */
    private int timeUpdate = 0;
    /** Time until next save. */
    private int timeSave = 0;
    /** Time until next advancement trigger check. */
    private int timeAdvCheck = 0;
    
    
    /** A map of Apocalypse world info per level. */
    private final Map<Level, WorldInfo> worldInfo = new HashMap<>();
    /** A map containing each online player's currently running events. */
    private final Map<UUID, Map<ApocalypseEventType<?>, AbstractEvent>> playerEvents = new HashMap<>();
    
    /** The current server instance. */
    private MinecraftServer server;
    /** Whether the current server instance has been shut down. */
    private boolean serverStopped = false;
    
    
    public PlayerDifficultyManager() { }
    
    
    /** @return The current time of day in the given level. */
    public static long queryDayTime( Level level ) {
        // TODO - Update once daytime definition can be changed
        //        Maybe look at the mod Time Control?
        return level.getDayTime() % References.DAY_LENGTH;
    }
    
    /**
     * Returns the difficulty of the nearest player.
     *
     * @param level        The World :)
     * @param livingEntity The entity to look for nearby players around.
     * @return The unscaled, raw difficulty of the nearest player.
     * Returns 0 if no player was found.
     */
    public static long getNearestPlayerDifficulty( LevelAccessor level, LivingEntity livingEntity ) {
        final Player player = level.getNearestPlayer( livingEntity, Double.MAX_VALUE );
        if( player != null ) return CapabilityHelper.getDifficulty( player );
        return 0;
    }
    
    /**
     * Returns the difficulty of the nearest player.
     *
     * @param level The World :)
     * @param pos   The block position look for nearby players around.
     * @return The unscaled, raw difficulty of the nearest player.
     * Returns 0 if no player was found.
     */
    public static long getNearestPlayerDifficulty( LevelAccessor level, BlockPos pos ) {
        final Player player = level.getNearestPlayer(
                pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5,
                Double.MAX_VALUE, false
        );
        if( player != null ) return CapabilityHelper.getDifficulty( player );
        return 0;
    }
    
    /**
     * @return True if the current moon phase in the overworld is a new moon.
     * <br>
     * Always returns false if {@link PlayerDifficultyManager#server} is null.
     */
    public boolean isNewMoon() {
        if( server == null ) return false;
        final ServerLevel world = server.overworld();
        // 4 is new moon
        return world.dimensionType().moonPhase( world.getDayTime() ) == 4;
    }
    
    /**
     * @return True if the current moon phase in the overworld is a full moon.
     * <br>
     * Always returns false if {@link PlayerDifficultyManager#server} is null.
     */
    public boolean isFullMoon() {
        if( server == null ) return false;
        final ServerLevel world = server.overworld();
        // 0 is full moon
        return world.dimensionType().moonPhase( world.getDayTime() ) == 0;
    }
    
    /**
     * @return True if {@link PlayerDifficultyManager#isFullMoon()} returns true and it is nighttime in the overworld.
     * <br>
     * Always returns false if {@link PlayerDifficultyManager#server} is null.
     */
    public boolean isFullMoonNight() {
        if( server == null ) return false;
        long dayTime = queryDayTime( server.overworld() );
        return isFullMoon() && dayTime > 13_000L && dayTime < 23_500L;
    }
    
    /** @return True if it is possible to rain in the specified level. */
    public static boolean canRain( ServerLevel level ) {
        DimensionType dimType = level.dimensionType();
        return dimType.hasSkyLight() && !dimType.hasCeiling() && !dimType.ultraWarm();
    }
    
    /** @return True if it is currently raining acid in the specified level. */
    public boolean isRainingAcid( ServerLevel level ) {
        return worldInfo.get( level ).isRainingAcid();
    }
    
    /** Called when the server is about to start. */
    @SubscribeEvent
    public void onServerAboutToStart( ServerAboutToStartEvent event ) {
        server = event.getServer();
        if( !server.isDedicatedServer() ) {
            // Update integrated server mod server config
            ServerConfigHelper.updateModServerConfig();
        }
    }
    
    /** Called when the server has finished loading and is ready for playing. */
    @SubscribeEvent
    public void onServerStarted( ServerStartedEvent event ) {
        serverStopped = false;
        event.getServer().getAllLevels().forEach( level -> worldInfo.put( level, new WorldInfo( level ) ) );
    }
    
    /** Called when the server is stopping. */
    @SubscribeEvent
    public void onServerStopping( ServerStoppingEvent event ) {
        // Clean up references and save player event data
        for( ServerPlayer player : server.getPlayerList().getPlayers() ) {
            saveEventData( player );
        }
        cleanup();
        serverStopped = true;
    }
    
    /** Called when a player logs into the server. */
    @SubscribeEvent( priority = EventPriority.HIGH )
    public void onPlayerLoggedIn( PlayerEvent.PlayerLoggedInEvent event ) {
        if( event.getEntity() instanceof ServerPlayer player ) {
            final ServerLevel playerLevel = player.serverLevel();
            
            // Load event data
            playerEvents.put( player.getUUID(), new HashMap<>() );
            loadEventData( player );
            
            // Update equipped lunar armor
            for( EquipmentSlot slot : MobEquipmentHandler.ARMOR_SLOTS ) {
                final ItemStack armorStack = player.getItemBySlot( slot );
                
                if( armorStack.getItem() instanceof LunarArmorItem ) {
                    LunarArmorItem.writeIndexToNBT( armorStack, playerLevel );
                }
            }
        }
    }
    
    /** Called when a player has logged out of the server. */
    @SubscribeEvent( priority = EventPriority.HIGH )
    public void onPlayerLoggedOut( PlayerEvent.PlayerLoggedOutEvent event ) {
        // Don't bother saving event data if the server has
        // been stopped as it will have been taken care of already.
        if( serverStopped ) return;
        
        if( event.getEntity() instanceof ServerPlayer player ) {
            saveEventData( player );
            
            for( AbstractEvent abstractEvent : playerEvents.get( player.getUUID() ).values() ) {
                abstractEvent.stop( player.serverLevel(), player );
            }
            playerEvents.remove( player.getUUID() );
        }
    }
    
    /** Called when a living entity is going to die. */
    @SubscribeEvent( priority = EventPriority.LOWEST )
    public void onPlayerDeath( LivingDeathEvent event ) {
        if( event.getEntity() instanceof ServerPlayer player ) {
            for( AbstractEvent abstractEvent : playerEvents.get( player.getUUID() ).values() ) {
                abstractEvent.onPlayerDeath( player, player.serverLevel() );
            }
            long difficulty = CapabilityHelper.getDifficulty( player );
            
            // Reduce difficulty if we should
            if( difficulty > 0 ) {
                ReductionType reductionType = ApocalypseConfig.DIFFICULTY.GENERAL.reductionType.get();
                switch( reductionType ) {
                    case LEVEL -> CapabilityHelper.setDifficulty( player, reduceLevels( difficulty ) );
                    case PERCENTAGE -> CapabilityHelper.setDifficulty( player, reducePercentage( difficulty ) );
                    case BOTH -> CapabilityHelper.setDifficulty( player,
                            reducePercentage( reduceLevels( difficulty ) ) );
                }
            }
        }
    }
    
    private static long reduceLevels( long currentDifficulty ) {
        return Math.max( 0L, currentDifficulty - CapabilityHelper.mulByDayLength( ApocalypseConfig.DIFFICULTY.GENERAL.reductionLevel.get() ) );
    }
    
    private static long reducePercentage( long currentDifficulty ) {
        double multiplier = 1.0 - ApocalypseConfig.DIFFICULTY.GENERAL.reductionPercentage.get();
        double daysDiff = CapabilityHelper.fractalDivByDayLength( currentDifficulty ) * multiplier;
        return Math.max( 0L, CapabilityHelper.mulByDayLength( daysDiff ) );
    }
    
    /** Called each game tick to update all players' difficulty properties and Apocalypse events. */
    @SubscribeEvent( priority = EventPriority.HIGH )
    public void onServerTick( TickEvent.ServerTickEvent event ) {
        if( event.phase == TickEvent.Phase.END ) {
            final MinecraftServer server = this.server;
            
            // Update lunar armor modifier index.
            calculateLunarArmorIndex( server );
            
            if( ++timeUpdate >= TICKS_PER_UPDATE ) {
                timeUpdate = 0;
                
                if( server.overworld().getGameTime() > 0L ) {
                    // Update player difficulty and event
                    for( ServerPlayer player : server.getPlayerList().getPlayers() ) {
                        // noinspection resource
                        if( player.level().isLoaded( BlockPos.containing( player.position() ) ) ) {
                            updatePlayerDifficulty( player );
                            
                            if( playerEvents.containsKey( player.getUUID() ) ) {
                                updatePlayerEvent( player );
                            }
                        }
                    }
                    // Update world info
                    if( !worldInfo.isEmpty() ) {
                        server.getAllLevels().forEach( level -> {
                            if( PlayerDifficultyManager.canRain( level ) ) {
                                final WorldInfo info = worldInfo.get( level );
                                if( info != null ) {
                                    if( level.isRaining() ) {
                                        if( !info.justStartedRaining() ) {
                                            info.setJustStartedRaining( true, level.random );
                                        }
                                    }
                                    else {
                                        info.setJustStartedRaining( false, level.random );
                                        info.setRainingAcid( false );
                                    }
                                }
                            }
                        } );
                    }
                }
            }
            // Save event data
            if( ++timeSave >= TICKS_PER_SAVE ) {
                timeSave = 0;
                
                for( ServerPlayer player : server.getPlayerList().getPlayers() ) {
                    saveEventData( player );
                }
            }
            // Check if players have passed their grace
            // period and grant the base achievement if so.
            if( ++timeAdvCheck >= TICKS_PER_ADV_CHECK ) {
                timeAdvCheck = 0;
                
                for( ServerPlayer player : server.getPlayerList().getPlayers() ) {
                    ApocalypseTriggers.PASSED_GRACE_PERIOD.trigger( player, CapabilityHelper.getDifficulty( player ) );
                }
            }
        }
    }
    
    /**
     * Calculates the Lunar Armor attribute modifier index and also writes it
     * to the NBT of any Lunar Armor pieces the players have equipped.
     * <br><br>
     * Used in {@link LunarArmorItem} to decide which armor attribute modifiers to use.
     */
    private void calculateLunarArmorIndex( MinecraftServer server ) {
        if( ++sporadicLunarIndexTime >= (ApocalypseConfig.MISC.OTHER.lunarEquipmentUpdateTime.get() * 20) ) {
            sporadicLunarIndexTime = 0;
            sporadicLunarArmorIndex = server.overworld().random.nextInt( LunarArmorItem.MAX_INDEX ) + 1;
        }
        final int lunarArmorModIndex;
        
        // Pick index based on moon phase
        if( isFullMoonNight() ) {
            lunarArmorModIndex = sporadicLunarArmorIndex;
        }
        else {
            lunarArmorModIndex = isNewMoon() ? -1 : 0;
        }
        if( currentLunarArmorIndex != lunarArmorModIndex ) {
            // Update clients if the new index differs from the previous
            for( ServerPlayer serverPlayer : server.getPlayerList().getPlayers() ) {
                boolean playSound = false;
                
                for( EquipmentSlot slot : MobEquipmentHandler.ARMOR_SLOTS ) {
                    ItemStack armorStack = serverPlayer.getItemBySlot( slot );
                    
                    if( armorStack.getItem() instanceof LunarArmorItem ) {
                        playSound = true;
                        LunarArmorItem.writeIndexToNBT( armorStack, serverPlayer.level() );
                    }
                }
                if( playSound ) {
                    // noinspection resource
                    serverPlayer.level().playSound(
                            null,
                            serverPlayer.blockPosition(),
                            ApocalypseObjects.SoundEvents.LUNAR_ARMOR_REACT.get(),
                            SoundSource.PLAYERS,
                            0.9F,
                            serverPlayer.getRandom().nextFloat() * 0.1F + 1.0F );
                }
            }
            currentLunarArmorIndex = lunarArmorModIndex;
        }
    }
    
    /** Updates the specified player's difficulty properties. */
    private void updatePlayerDifficulty( ServerPlayer player ) {
        final long maxDifficulty = CapabilityHelper.getMaxDifficulty( player );
        long currentDifficulty = CapabilityHelper.getDifficulty( player );
        double partialDifficulty = CapabilityHelper.getPartialDifficulty( player );
        double difficultyMultiplier = 1.0D;
        boolean maxDifficultyReached = maxDifficulty >= 0 && currentDifficulty >= maxDifficulty;
        
        if( !maxDifficultyReached && !player.isCreative() && !player.isSpectator() ) {
            
            // Apply multiplayer difficulty multiplier, if enabled.
            final int playerCount = server.getPlayerCount();
            if( playerCount > 1 && ApocalypseConfig.DIFFICULTY.GENERAL.multiplayerMultiplier.get() > 1.0D ) {
                difficultyMultiplier = ApocalypseConfig.DIFFICULTY.GENERAL.multiplayerMultiplier.get();
            }
            
            // Apply dimension difficulty rate penalty if any player is in a dimension with a penalty multiplier
            double dimensionPenalty = ApocalypseConfig.DIFFICULTY.GENERAL.dimensionPenaltyList.getOrElse( EnvironmentContext.withTarget( player ), 1.0 );
            if( dimensionPenalty != 1.0 ) {
                difficultyMultiplier *= dimensionPenalty;
            }
            
            if( difficultyMultiplier > 0.0 ) {
                partialDifficulty += TICKS_PER_UPDATE * difficultyMultiplier;
                long fullTicks = (long) partialDifficulty;
                if( fullTicks > 0 ) {
                    currentDifficulty += fullTicks;
                    partialDifficulty -= fullTicks;
                }
                CapabilityHelper.setPartialDifficulty( player, partialDifficulty );
            }
        }
        // Update difficulty stuff on clients
        CapabilityHelper.setDifficulty( player, currentDifficulty );
        CapabilityHelper.setDifficultyMult( player, difficultyMultiplier );
    }
    
    /**
     * Updates the given player's current Apocalypse events.
     * Checks for events that should start up, and stops events that should no longer run.
     *
     * @param player The player to update event for.
     */
    @SuppressWarnings( "ConstantConditions" )
    public void updatePlayerEvent( ServerPlayer player ) {
        final ServerLevel level = player.serverLevel();
        final Map<ApocalypseEventType<?>, AbstractEvent> events = playerEvents.get( player.getUUID() );
        final double scaledDifficulty = CapabilityHelper.getScaledDifficulty( player );
        
        // Remove running events that no longer qualify to run
        events.values().removeIf( ( abstractEvent ) -> {
            if( !ApocalypseEventRegistry.isEnabled( abstractEvent.getType() )
                    || !abstractEvent.shouldContinueRunning( level, player, scaledDifficulty, this ) ) {
                return stopEvent( player, abstractEvent );
            }
            return false;
        } );
        
        // Tick running events
        for( AbstractEvent abstractEvent : events.values() ) {
            abstractEvent.update( level, player, this );
        }
        
        // Check for events to start
        ApocalypseEventRegistry.forEachEnabled( ( id, type ) -> {
            if( !events.containsKey( type ) ) {
                IEventPredicate startPredicate = type.getStartPredicate();
                
                if( startPredicate != null && startPredicate.test( level, player, scaledDifficulty, this ) ) {
                    startEvent( player, type );
                }
            }
        } );
    }
    
    /**
     * Starts the specified Apocalypse event for the given player, if possible.
     *
     * @param player    The player to start the event for.
     * @param eventType The event type of the event to start.
     */
    private void startEvent( ServerPlayer player, ApocalypseEventType<?> eventType ) {
        final int eventId = eventType.getId();
        // Allow listeners to prevent the event from starting
        if( ApocalypseEventFactory.fireApocalypseEventStarting( player, eventId ) ) return;
        
        final AbstractEvent newEvent = eventType.createEvent();
        newEvent.onStart( server, player );
        playerEvents.get( player.getUUID() ).put( eventType, newEvent );
        
        // Display startup message, if enabled
        EventConfig cfg = eventType.getConfig().get();
        Component startMsg = eventType.getStartMessage();
        if( cfg.BASE.showMessages.get() && startMsg != null ) {
            player.displayClientMessage( eventType.getStartMessage(), !cfg.BASE.showMsgInChat.get() );
        }
        // Notify listeners that this event has started
        ApocalypseEventFactory.fireApocalypseEventStarted( true, player, eventId );
    }
    
    /**
     * Stops the specified Apocalypse event for the given player, if possible.
     *
     * @param player The player to stop the event for.
     * @param event  The event to stop.
     * @return True if the event stopped.
     */
    private boolean stopEvent( ServerPlayer player, AbstractEvent event ) {
        final boolean ended;
        final int eventId = event.getType().getId();
        
        // Allow listeners to prevent the event from ending
        if( ApocalypseEventFactory.fireApocalypseEventEnding( player, eventId ) ) {
            ended = false;
        }
        else {
            event.onEnd( server, player );
            ended = true;
        }
        // Notify listeners that this event has ended.
        ApocalypseEventFactory.fireApocalypseEventEnded( true, player, eventId );
        return ended;
    }
    
    /**
     * @return A set containing the event types for every running Apocalypse event for the specified player.
     * Returns null if the internal event map does not contain a key of the given player's UUID.
     */
    @Nullable
    public Set<ApocalypseEventType<?>> getEventTypes( ServerPlayer player ) {
        final UUID uuid = player.getUUID();
        return playerEvents.containsKey( uuid ) ? ImmutableSet.copyOf( playerEvents.get( uuid ).keySet() ) : null;
    }
    
    /**
     * @return The specified player's currently running event
     * associated with the given event type. Returns null if the event is not running.
     */
    @Nullable
    public AbstractEvent getEvent( ServerPlayer player, ApocalypseEventType<?> eventType ) {
        UUID uuid = player.getUUID();
        if( !playerEvents.containsKey( uuid ) ) return null;
        return playerEvents.get( uuid ).getOrDefault( eventType, null );
    }
    
    /** Resets timers and misc temporary data. */
    private void cleanup() {
        server = null;
        timeUpdate = 0;
        timeSave = 0;
        timeAdvCheck = 0;
        playerEvents.clear();
        worldInfo.clear();
    }
    
    /**
     * Loads all Apocalypse event data for the specified player.
     *
     * @see PlayerDifficultyManager#onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent)
     */
    public void loadEventData( ServerPlayer player ) {
        final CompoundTag persistentData = player.getPersistentData();
        
        if( NBTHelper.containsList( persistentData, KEY_EVENT_DATA_LIST ) ) {
            final List<CompoundTag> eventDataList = NBTHelper.getCompoundList( persistentData, KEY_EVENT_DATA_LIST );
            
            for( CompoundTag eventData : eventDataList ) {
                try {
                    if( NBTHelper.containsNumber( eventData, AbstractEvent.TAG_EVENT_ID ) ) {
                        final ApocalypseEventType<?> eventType = ApocalypseEventRegistry.getFromId( eventData.getInt( AbstractEvent.TAG_EVENT_ID ) );
                        
                        if( eventType != null ) {
                            AbstractEvent event = eventType.createEvent();
                            event.read( eventData, player, player.serverLevel() );
                            playerEvents.get( player.getUUID() ).put( eventType, event );
                        }
                    }
                }
                catch( Exception e ) {
                    Apocalypse.LOG.error( "Failed to load mod event data for player with UUID {}.", player.getUUID() );
                    // noinspection CallToPrintStackTrace
                    e.printStackTrace();
                }
            }
        }
    }
    
    /**
     * Saves all Apocalypse event data for the specified player.
     *
     * @see PlayerDifficultyManager#onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent)
     * @see PlayerDifficultyManager#onServerStopping(ServerStoppingEvent)
     * @see PlayerDifficultyManager#onServerTick(TickEvent.ServerTickEvent)
     */
    public void saveEventData( ServerPlayer player ) {
        if( !playerEvents.containsKey( player.getUUID() ) ) return;
        
        try {
            final CompoundTag persistentData = player.getPersistentData();
            final ListTag listTag = new ListTag();
            
            for( AbstractEvent abstractEvent : playerEvents.get( player.getUUID() ).values() ) {
                CompoundTag tag = new CompoundTag();
                abstractEvent.write( tag );
                listTag.add( tag );
            }
            persistentData.put( KEY_EVENT_DATA_LIST, listTag );
        }
        catch( Exception e ) {
            Apocalypse.LOG.info( "Failed to save player event data for player with UUID {}", player.getUUID() );
            // noinspection CallToPrintStackTrace
            e.printStackTrace();
        }
    }
    
    /**
     * @return The current lunar armor attribute modifier index.
     * @see LunarArmorItem#writeIndexToNBT(ItemStack, Level)
     */
    public int getLunarArmorModIndex() {
        return currentLunarArmorIndex;
    }
    
    
    /** Contains various level information Apocalypse uses for events and whatnot. */
    public static class WorldInfo {
        
        /** The save data ID to use when writing {@link #savedData} to the level. */
        protected static final String SAVE_DATA_ID = Apocalypse.rl( "world_info" ).toString();
        
        /** The level that this world info is storing data for. */
        private final ServerLevel level;
        /** The level save data instance for this world info. */
        private final WorldInfoSavedData savedData;
        
        /** True if it just started raining this tick. */
        private boolean justStartedRaining;
        /** True if it is currently raining acid in the level associated with this world info. */
        private boolean isRainingAcid;
        
        
        /** Creates a new world info instance with the specified level. */
        private WorldInfo( ServerLevel level ) {
            this.level = level;
            this.savedData = level.getDataStorage().computeIfAbsent( this::load, () -> new WorldInfoSavedData( this ), SAVE_DATA_ID );
        }
        
        /** Updates the {@link #isRainingAcid} field for this world info and notifies clients. */
        protected void setRainingAcid( boolean value ) {
            isRainingAcid = value;
            
            if( value && ApocalypseConfig.ACID_RAIN.GENERAL.acidRainDurationMulti.getDouble() != 1.0 &&
                    level.getLevelData() instanceof ServerLevelData levelData ) { // Should always be true; but just in case
                levelData.setRainTime( Math.max( 1, (int) (levelData.getRainTime() *
                        ApocalypseConfig.ACID_RAIN.GENERAL.acidRainDurationMulti.getDouble()) ) );
            }
            
            savedData.setDirty();
            
            for( ServerPlayer player : level.players() ) {
                NetworkHelper.sendSimpleClientTaskRequest( player, value ? S2CSimpleClientTask.SET_ACID_RAIN : S2CSimpleClientTask.REMOVE_ACID_RAIN );
            }
        }
        
        /** @return True if it is currently raining acid in the level associated with this world info. */
        public boolean isRainingAcid() {
            return isRainingAcid;
        }
        
        /**
         * Updates the {@link #justStartedRaining} field for this world info. If {@code value}
         * is true, the configured acid rain event chance is rolled, maybe starting the event.
         */
        public void setJustStartedRaining( boolean value, RandomSource random ) {
            justStartedRaining = value;
            
            if( value && random.nextDouble() < ApocalypseConfig.ACID_RAIN.GENERAL.acidRainChance.get() ) {
                setRainingAcid( true );
            }
        }
        
        /** @return True if it just started raining in the level associated with this world info (this tick). */
        public boolean justStartedRaining() {
            return justStartedRaining;
        }
        
        /** Used by this world info's {@link #savedData} instance to load from NBT. */
        protected WorldInfoSavedData load( CompoundTag compoundNBT ) {
            WorldInfoSavedData savedData = new WorldInfoSavedData( this );
            
            if( compoundNBT.contains( "RainingAcid", Tag.TAG_BYTE ) ) {
                isRainingAcid = compoundNBT.getBoolean( "RainingAcid" );
            }
            return savedData;
        }
        
        /**
         * A level saved data implementation used to write
         * world info data that needs to persist to disk.
         */
        protected static class WorldInfoSavedData extends SavedData {
            
            /** The {@link WorldInfo} instance associated with this saved data. */
            private final WorldInfo worldInfo;
            
            
            /** Creates a new instance for the specified world info. */
            public WorldInfoSavedData( WorldInfo info ) {
                worldInfo = info;
            }
            
            /** Saves this saved data instance to NBT. */
            @Override
            public CompoundTag save( CompoundTag compoundNBT ) {
                compoundNBT.putBoolean( "RainingAcid", worldInfo.isRainingAcid );
                return compoundNBT;
            }
        }
    }
}