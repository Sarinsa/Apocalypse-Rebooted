package com.toast.apocalypse.common.core;

import com.toast.apocalypse.api.IApocalypseApi;
import com.toast.apocalypse.api.impl.ApocalypseApiImpl;
import com.toast.apocalypse.api.plugin.ApocalypsePlugin;
import com.toast.apocalypse.api.plugin.IApocalypsePlugin;
import com.toast.apocalypse.common.command.CommandRegister;
import com.toast.apocalypse.common.core.config.ApocalypseConfig;
import com.toast.apocalypse.common.core.config.ApocalypseServerConfig;
import com.toast.apocalypse.common.core.difficulty.PlayerDifficultyManager;
import com.toast.apocalypse.common.core.mod_event.ApocalypseEventRegistry;
import com.toast.apocalypse.common.core.register.*;
import com.toast.apocalypse.common.listener.CapabilityAttachListener;
import com.toast.apocalypse.common.listener.GameEventListener;
import com.toast.apocalypse.common.network.PacketHandler;
import com.toast.apocalypse.common.triggers.ApocalypseTriggers;
import com.toast.apocalypse.common.util.VersionCheckHelper;
import com.toast.apocalypse.datagen.lang.TranslationKey;
import fathertoast.crust.api.config.common.ConfigManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.event.lifecycle.FMLLoadCompleteEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

@Mod( Apocalypse.MOD_ID )
public final class Apocalypse {
    
    /* Features list:
     * (KEY: - = complete in current version, o = incomplete feature from previous version,
     *       + = incomplete new feature, ? = feature to consider adding)
     *
     *  - general
     *      - custom per-player difficulty system
     *      - special game events:
     *          - lunar siege
     *          - acid rain
     *          - thunderstorm
     *          - call of the shadows
     *  - advancements
     *      - root (The Apocalypse)
     *      - toasty (Secret Snack)
     *      - less grumpy (Slightly Less Grumpy)
     *      - midnight steel (Moon Alloy)
     *  - commands
     *      - /apocalypse difficulty (set|max) [<players>] <difficulty>
     *      - /apocalypse nextFullMoon
     *      - /apocalypse debug [<player>]
     *  - blocks
     *      - dead plant blocks
     *      - midnightsteel block
     *      - dynamic trap
     *      - lunar phase sensor
     *      - lightsources that fizzle out in rain:
     *          - wet torch
     *  - items
     *      - spawn eggs
     *      - bucket helmet
     *      - lunar clock
     *      - midnightsteel ingot
     *      - fragmented soul
     *      - fatherly toast
     *      - lunar armor set
     *      ? apoclaypse compendium
     *  - entities
     *      - fearwolf
     *      - shadefiend
     *      - lunar mobs:
     *          - breecher
     *          - grump
     *          - ghost
     *          - seeker
     *          - destroyer
     *      - projectiles:
     *          - monster fishhook
     *          - seeker fireball
     *          - destroyer fireball
     *  - dynamic traps
     *      - ghost freeze
     *      - armor break
     *      ? gust (applies great knockback to nearby mobs)
     *
     * Possible future additions:
     *  - Custom Obsidian block with durability, being able to withstand multiple explosions.
     *      - Chance to take damage based on explosion strength?
     */
    
    
    /** The mod's ID. **/
    public static final String MOD_ID = IApocalypseApi.MOD_ID;
    /** The mod's display name. */
    public static final String MOD_NAME = "Apocalypse Rebooted";
    /** A logger instance with this mod's ID as its name. **/
    public static final Logger LOG = LogManager.getLogger( MOD_ID );
    /** The instance of the mod class. */
    public static Apocalypse INSTANCE;
    
    /** Difficulty manager instance. */
    private final PlayerDifficultyManager difficultyManager = new PlayerDifficultyManager();
    /** API instance. */
    private final ApocalypseApiImpl api = new ApocalypseApiImpl();
    /** Packet handler instance. */
    private final PacketHandler packetHandler = new PacketHandler();
    
    
    public Apocalypse( FMLJavaModLoadingContext context ) {
        INSTANCE = this;
        
        // Static init stuff
        ApocalypseEventRegistry.init();
        ApocalypseTriggers.init();
        
        ConfigManager.create( "Apocalypse Rebooted", Apocalypse.MOD_ID );
        
        final IEventBus eventBus = context.getModEventBus();
        
        // Register mod event listeners
        eventBus.addListener( ApocalypseTrapTypes::onRegistryCreate );
        eventBus.addListener( ApocalypseEntities::createEntityAttributes );
        eventBus.addListener( ApocalypseEntities::registerEntitySpawnPlacement );
        eventBus.addListener( ApocalypseItems::onCreativeTabPopulate );
        eventBus.addListener( this::onCommonSetup );
        eventBus.addListener( this::onLoadComplete );
        
        // Register game event listeners
        MinecraftForge.EVENT_BUS.register( new GameEventListener() );
        MinecraftForge.EVENT_BUS.register( new CapabilityAttachListener() );
        MinecraftForge.EVENT_BUS.register( getDifficultyManager() );
        MinecraftForge.EVENT_BUS.addListener( CommandRegister::registerCommands );
        MinecraftForge.EVENT_BUS.addListener( ApocalypseEventRegistry::onConfigLoad );
        
        // Register game objects
        ApocalypseBlocks.register( eventBus );
        ApocalypseItems.register( eventBus );
        ApocalypseSounds.register( eventBus );
        ApocalypseMobEffects.register( eventBus );
        ApocalypseMenus.register( eventBus );
        ApocalypseEntities.register( eventBus );
        ApocalypseParticles.register( eventBus );
        ApocalypseLootMods.register( eventBus );
        ApocalypseTrapTypes.register( eventBus );
        ApocalypseRecipeTypes.register( eventBus );
        ApocalypseRecipeSerializers.register( eventBus );
        ApocalypseBlockEntities.register( eventBus );
        ApocalypseArgumentTypes.register( eventBus );
        
        // Missing mapping listeners
        MinecraftForge.EVENT_BUS.addListener( ApocalypseBlocks::onMissingMappings );
        MinecraftForge.EVENT_BUS.addListener( ApocalypseItems::onMissingMappings );
        
        // Crust does not support per-world / server configs, so for now we use Forge's
        context.registerConfig( ModConfig.Type.SERVER, ApocalypseServerConfig.SERVER_SPEC );
    }
    
    /** Called when the game enters the {@link net.minecraftforge.fml.ModLoadingStage#COMMON_SETUP} loading stage. */
    public void onCommonSetup( FMLCommonSetupEvent event ) {
        packetHandler.registerMessages();
        event.enqueueWork( ApocalypseConfig::initialize );
    }
    
    /** Called when the game enters the {@link net.minecraftforge.fml.ModLoadingStage#COMPLETE} loading stage. */
    public void onLoadComplete( FMLLoadCompleteEvent event ) {
        event.enqueueWork( () -> {
            loadPlugins();
            VersionCheckHelper.setUpdateMessage();
        } );
    }
    
    /** Looks for Apocalypse plugins and attempts to load them. */
    private void loadPlugins() {
        ModList.get().getAllScanData().forEach( scanData -> {
            scanData.getAnnotations().forEach( annotationData -> {
                
                /// Look for classes annotated with {@link ApocalypsePlugin}
                if( annotationData.annotationType().getClassName().equals( ApocalypsePlugin.class.getName() ) ) {
                    final String modId = (String) annotationData.annotationData().getOrDefault( "modId", "" );
                    
                    if( modId.isEmpty() || ModList.get().isLoaded( modId ) ) {
                        try {
                            final Class<?> pluginClass = Class.forName( annotationData.memberName() );
                            
                            if( IApocalypsePlugin.class.isAssignableFrom( pluginClass ) ) {
                                IApocalypsePlugin plugin = (IApocalypsePlugin) pluginClass.getConstructor().newInstance();
                                plugin.load( getApi() );
                                LOG.info( "Found Apocalypse plugin at {} with plugin ID: {}", annotationData.memberName(), plugin.getPluginId() );
                            }
                        }
                        catch( Exception e ) {
                            LOG.error( "Failed to load Apocalypse plugin at {}! Damn dag nabit damnit!", annotationData.memberName() );
                            // noinspection CallToPrintStackTrace
                            e.printStackTrace();
                        }
                    }
                }
            } );
        } );
    }
    
    
    /** @return A resource location of the specified path, under this mod's namespace. */
    public static ResourceLocation rl( String path ) {
        return ResourceLocation.fromNamespaceAndPath( MOD_ID, path );
    }
    
    /** @return A translation key of the specified key and translation string, under this mod's namespace. */
    public static TranslationKey tk( String key, String translation ) { return TranslationKey.of( MOD_ID, key, translation ); }
    
    /** @return The difficulty manager instance. */
    public PlayerDifficultyManager getDifficultyManager() {
        return difficultyManager;
    }
    
    /** @return The Apocalypse API instance. */
    public ApocalypseApiImpl getApi() {
        return api;
    }
}