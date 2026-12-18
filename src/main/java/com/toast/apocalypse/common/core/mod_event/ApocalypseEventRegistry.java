package com.toast.apocalypse.common.core.mod_event;

import com.toast.apocalypse.api.event.ApocalypseEvent;
import com.toast.apocalypse.common.core.config.ApocalypseConfig;
import com.toast.apocalypse.common.core.config.base.EventConfig;
import com.toast.apocalypse.common.core.mod_event.events.*;
import fathertoast.crust.api.event.config.CrustConfigEvent;
import net.minecraft.network.chat.Component;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.jetbrains.annotations.ApiStatus;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

/**
 * The registry for Apocalypse's event types.
 * Intended for internal use. Other mods can register their own events if desired, but it is not really supported.
 */
// TODO - Maybe just use a Forge registry after all
public class ApocalypseEventRegistry {
    
    /** A map containing all registered event types mapped to their numerical ID. */
    private static final Map<Integer, ApocalypseEventType<?>> EVENTS = new HashMap<>();
    /**
     * A map containing all currently enabled event types mapped to their numerical ID.
     * This map is updated whenever an event config is reloaded.
     */
    private static final Map<Integer, ApocalypseEventType<?>> ENABLED_EVENTS = new ConcurrentHashMap<>();
    
    
    //---------------------------------------------------------------//
    //                        Event Types                            //
    //---------------------------------------------------------------//
    
    public static final ApocalypseEventType<?> LUNAR_SIEGE = register( ApocalypseEvent.EventIds.LUNAR_SIEGE, "lunar_siege",
            FullMoonEvent::new, FullMoonEvent.STARTUP_COMPONENT.get(), IEventPredicate.risingEdge( FullMoonEvent::canStart ),
            () -> ApocalypseConfig.LUNAR_SIEGE );
    
    public static final ApocalypseEventType<?> THUNDERSTORM = register( ApocalypseEvent.EventIds.THUNDERSTORM, "thunderstorm",
            ThunderstormEvent::new, ThunderstormEvent.STARTUP_COMPONENT.get(), ThunderstormEvent::canStart,
            () -> ApocalypseConfig.THUNDERSTORM );
    
    public static final ApocalypseEventType<?> ACID_RAIN = register( ApocalypseEvent.EventIds.ACID_RAIN, "acid_rain",
            AcidRainEvent::new, AcidRainEvent.STARTUP_COMPONENT.get(), AcidRainEvent::canStart,
            () -> ApocalypseConfig.ACID_RAIN );
    
    public static final ApocalypseEventType<?> CALL_OF_THE_SHADOWS = register( ApocalypseEvent.EventIds.CALL_OF_THE_SHADOWS, "call_of_the_shadows",
            DarknessEvent::new, null, DarknessEvent::canStart,
            () -> ApocalypseConfig.CALL_OF_THE_SHADOWS );
    
    
    /**
     * Looks through the event registry for an entry that
     * has the given numerical ID and returns it.
     * If one isn't found, this returns null.
     */
    @Nullable
    public static ApocalypseEventType<?> getFromId( int id ) {
        if( !EVENTS.containsKey( id ) ) {
            return null;
        }
        return EVENTS.get( id );
    }
    
    /** @return An iterable view of all registered event types. */
    public static Iterable<ApocalypseEventType<?>> allTypes() {
        return EVENTS.values();
    }
    
    /**
     * Performs the given action for each entry in the {@link #ENABLED_EVENTS} map.
     * This should not be called before Apocalypse's configs have been initialized.
     */
    public static void forEachEnabled( BiConsumer<Integer, ApocalypseEventType<?>> action ) {
        ENABLED_EVENTS.forEach( action );
    }
    
    /** @return True if the given event type is enabled. */
    public static boolean isEnabled( ApocalypseEventType<?> event ) {
        return ENABLED_EVENTS.containsKey( event.getId() );
    }
    
    /**
     * Called when a Crust config is loaded.
     * <br><br>
     * This is registered as a listener in
     * {@link com.toast.apocalypse.common.core.Apocalypse#Apocalypse(FMLJavaModLoadingContext) Apocalypse's mod constructor}.
     */
    public static void onConfigLoad( CrustConfigEvent.File.Loaded event ) {
        if( !(event.file instanceof EventConfig) ) return;
        
        for( ApocalypseEventType<?> type : allTypes() ) {
            EventConfig cfg = type.getConfig().get();
            // Check if the loaded config is the currently iterated event type's config
            if( cfg == event.file ) {
                int id = type.getId();
                
                if( cfg.BASE.enabled.get() ) {
                    ENABLED_EVENTS.put( id, type );
                }
                else {
                    ENABLED_EVENTS.remove( id );
                }
            }
        }
    }
    
    /**
     * Registers a new event type to the event registry and returns it.
     *
     * @param id               The numerical ID of this event type.
     * @param name             The named id of this event type.
     * @param factory          The event factory of this event type. Used to instantiate a new event.
     * @param startMessage     The translation key for the message that should be displayed to the player when the event starts.
     * @param startupPredicate The predicate used for testing if this event can start.
     */
    @ApiStatus.Internal
    public static <T extends AbstractEvent> ApocalypseEventType<T> register( int id, String name, ApocalypseEventType.IEventFactory<T> factory,
                                                                             @Nullable Component startMessage, IEventPredicate startupPredicate,
                                                                             Supplier<EventConfig> cfgSupplier ) {
        Objects.requireNonNull( factory );
        
        final ApocalypseEventType<T> eventType = new ApocalypseEventType<>( id, name, factory, startMessage, startupPredicate, cfgSupplier );
        if( EVENTS.put( id, eventType ) != null ) {
            throw new IllegalArgumentException( "Attempted to register Apocalypse event with duplicate ID: " + id );
        }
        return eventType;
    }
    
    // Class loading epic moment
    public static void init() { }
}
