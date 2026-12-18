package com.toast.apocalypse.common.core.mod_event;

import com.toast.apocalypse.common.core.config.base.EventConfig;
import com.toast.apocalypse.common.core.mod_event.events.AbstractEvent;
import net.minecraft.network.chat.Component;

import javax.annotation.Nullable;
import java.util.function.Supplier;

public class ApocalypseEventType<T extends AbstractEvent> {
    
    /** This event type's event factory. Used when starting up new events. */
    private final IEventFactory<T> factory;
    /** The numerical ID of this event type. */
    private final int id;
    /** The readable name of this event type. */
    private final String name;
    
    /** This event type's startup message. */
    @Nullable
    private final Component startMessage;
    /** This event type's startup predicate. */
    @Nullable
    private final IEventPredicate startPredicate;
    
    /** This event type's config supplier. */
    private final Supplier<? extends EventConfig> cfgSupplier;
    
    
    /**
     * Creates a new instance.
     *
     * @param id             The numerical ID of the event type.
     * @param name           The name of the event type.
     * @param factory        This event type's event factory.
     * @param startMessage   The startup message to display.
     * @param startPredicate A predicate that must evaluate as true for this event type to start its event.
     *                       This should be null for events that are intended to be manually started.
     * @param cfgSupplier    A supplier that returns the event config associated with this event type.
     */
    public ApocalypseEventType( int id, String name, IEventFactory<T> factory, @Nullable Component startMessage,
                                @Nullable IEventPredicate startPredicate, Supplier<? extends EventConfig> cfgSupplier ) {
        this.factory = factory;
        this.name = name;
        this.id = id;
        this.startMessage = startMessage;
        this.startPredicate = startPredicate;
        this.cfgSupplier = cfgSupplier;
    }
    
    
    /** @return A new event instance using this event type's factory. */
    public final T createEvent() {
        return factory.create( this );
    }
    
    /** The ID of this event type. */
    public final int getId() {
        return id;
    }
    
    /** @return The component to display to the player when the event starts. */
    @Nullable
    public final Component getStartMessage() {
        return startMessage;
    }
    
    /**
     * @return This event type's start predicate with the conditions that must be met
     * for the event type to start the event.<br>
     * If this is null, assume the event is meant to be started manually and
     * not by {@link com.toast.apocalypse.common.core.difficulty.PlayerDifficultyManager}
     */
    @Nullable
    public final IEventPredicate getStartPredicate() {
        return startPredicate;
    }
    
    /** @return This event type's config supplier. */
    public final Supplier<? extends EventConfig> getConfig() {
        return cfgSupplier;
    }
    
    /**
     * @return The name of this event. Should follow a format like this:<br>
     * "the_event_name"
     */
    public String getName() {
        return name;
    }
    
    @Override
    public String toString() {
        return getId() + "," + getName();
    }
    
    public interface IEventFactory<T> {
        T create( ApocalypseEventType<?> type );
    }
}
