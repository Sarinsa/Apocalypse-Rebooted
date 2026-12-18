package com.toast.apocalypse.common.core.config.base;

import fathertoast.crust.api.config.common.AbstractConfigCategory;
import fathertoast.crust.api.config.common.AbstractConfigFile;
import fathertoast.crust.api.config.common.ConfigManager;
import fathertoast.crust.api.config.common.field.BooleanField;

/** The base config class for an Apocalypse event config. */
public abstract class EventConfig extends AbstractConfigFile {
    
    /** The base settings category for this event config. */
    public final Base BASE;
    
    
    /**
     * @param cfgManager      The mod's config manager.
     * @param cfgName         Name for the new config file. May include a file path (e.g. "folder/subfolder/filename").
     * @param enabledDesc     A custom description for this config's "enabled" boolean field.
     * @param clientOnly      True if this config only exists on the client side.
     * @param fileDescription Opening file comment to describe/summarize the contents of the file.
     *                        Each string is printed as a separate line.
     */
    public EventConfig( ConfigManager cfgManager, String cfgName, String enabledDesc, boolean clientOnly, String... fileDescription ) {
        super( cfgManager, cfgName, clientOnly, fileDescription );
        BASE = new Base( this, enabledDesc );
    }
    
    
    /** A base category containing the fundamental settings that all events have. */
    public static class Base extends AbstractConfigCategory<EventConfig> {
        
        public final BooleanField enabled;
        
        public final BooleanField showMessages;
        public final BooleanField showMsgInChat;
        
        
        /** @param parent The config file containing this category. */
        public Base( EventConfig parent, String enabledDesc ) {
            super( parent, "base", "The base settings for this event." );
            
            enabled = SPEC.define( new BooleanField( "enabled", true, enabledDesc ) );
            
            SPEC.newLine();
            
            showMessages = SPEC.define( new BooleanField( "event_messages.show", true,
                    "If true, this event's messages (such as its startup message) will be displayed to the player." ) );
            showMsgInChat = SPEC.define( new BooleanField( "event_messages.as_chat", false,
                    "If true, and the above option is enabled, messages sent by this event will be sent in chat." ) );
        }
    }
}
