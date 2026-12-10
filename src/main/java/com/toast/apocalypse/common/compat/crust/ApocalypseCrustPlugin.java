package com.toast.apocalypse.common.compat.crust;

import com.toast.apocalypse.common.core.Apocalypse;
import fathertoast.crust.api.CrustPlugin;
import fathertoast.crust.api.ICrustApi;
import fathertoast.crust.api.ICrustPlugin;
import fathertoast.crust.api.entity.IPlayerVelocityWatcher;
import net.minecraft.resources.ResourceLocation;

/** Apocalypse's Crust plugin implementation. */
@CrustPlugin
@SuppressWarnings( "unused" )
public class ApocalypseCrustPlugin implements ICrustPlugin {
    
    /** This plugin's ID. */
    private static final ResourceLocation ID = Apocalypse.rl( "apocalypse_crust" );
    /** Crust's velocity watcher instance. */
    public static IPlayerVelocityWatcher VELOCITY_WATCHER = null;
    
    
    /** Called by Crust after {@link net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent}. */
    @Override
    public void onLoad( ICrustApi apiInstance ) {
        VELOCITY_WATCHER = apiInstance.getPlayerVelocityWatcher();
    }
    
    /** @return A ResourceLocation representing the ID of this plugin. */
    @Override
    public ResourceLocation getId() {
        return ID;
    }
}
