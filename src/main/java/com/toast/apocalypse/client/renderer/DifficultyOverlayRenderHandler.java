package com.toast.apocalypse.client.renderer;

import com.mojang.blaze3d.systems.RenderSystem;
import com.toast.apocalypse.api.client.IDifficultyOverlayHelper;
import com.toast.apocalypse.client.ApocalypseKeyBindings;
import com.toast.apocalypse.common.capability.CapabilityHelper;
import com.toast.apocalypse.common.core.Apocalypse;
import com.toast.apocalypse.datagen.lang.TranslationKey;
import fathertoast.crust.api.config.common.value.CrustAnchor;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.BossHealthOverlay;
import net.minecraft.client.player.LocalPlayer;
import net.minecraftforge.client.gui.overlay.ForgeGui;

import static com.toast.apocalypse.client.ClientRegister.CLIENT_CONFIG;

public class DifficultyOverlayRenderHandler {
    
    public static final TranslationKey DIFFICULTY = Apocalypse.tk( "apocalypse.hud.difficulty",
            "Difficulty: %s" );
    public static final TranslationKey DIFFICULTY_RATE = Apocalypse.tk( "apocalypse.hud.rate",
            "Rate: %s" );
    
    /** True if the overlay is active and rendering this frame. */
    private static boolean IS_RENDERING;
    
    // TODO - Make this a configurable list of colors
    /** Color sequence for the difficulty counter. */
    private static final int[] COLORS = {
            0xFFFFFF, 0x88FFFF, 0x88FF88, 0xFFFF88, 0xFFBB88, 0xFF8888
    };
    /** The amount of difficulty levels to pass before changing color. */
    public static long COLOR_THRESHOLD;
    
    /** The current GUI x-position the difficulty text is being drawn at. */
    private static int X_POS;
    /** The current GUI y-position the difficulty text is being drawn at. */
    private static int Y_POS;
    
    /** Used to toggle the difficulty overlay on/off. */
    public static boolean VISIBLE = true;
    
    
    /** Renders the client player's current Apocalypse difficulty level. */
    public static void renderDifficulty( ForgeGui gui, GuiGraphics guiGraphics, int width, int height ) {
        // Reset flag
        IS_RENDERING = false;
        
        // Check if we can render based on the current display mode
        final IDifficultyOverlayHelper.DisplayMode displayMode = CLIENT_CONFIG.DIFFICULTY_OVERLAY.displayMode.get();
        if( !shouldRender( displayMode ) ) {
            return;
        }
        
        final LocalPlayer player = gui.getMinecraft().player;
        
        // Abort if player entity doesn't exist for whatever reason
        if( player == null ) return;
        // Check if we should render in creative mode
        if( player.isCreative() && !CLIENT_CONFIG.DIFFICULTY_OVERLAY.renderDifficultyInCreative.get() ) return;
        
        final long maxDifficulty = CapabilityHelper.getMaxDifficulty( player );
        
        // Don't bother rendering the difficulty when it will
        // constantly be at 0 or if the player is dead.
        if( maxDifficulty == 0L || player.isDeadOrDying() )
            return;
        
        // Passed all checks, flag as active
        IS_RENDERING = true;
        
        // Build the difficulty text
        final long difficulty = CapabilityHelper.getDifficulty( player );
        final double multiplier = CapabilityHelper.getDifficultyMult( player );
        final StringBuilder builder = new StringBuilder();
        
        builder.append( getFormattedDifficulty( difficulty ) );
        
        // Append multiplier, if it is significant
        if( multiplier != 1.0 ) {
            builder.append( " " );
            builder.append( getFormattedMultiplier( multiplier ) );
        }
        final Font font = gui.getFont();
        final CrustAnchor xAnchor = CLIENT_CONFIG.DIFFICULTY_OVERLAY.xAnchor.get();
        final CrustAnchor yAnchor = CLIENT_CONFIG.DIFFICULTY_OVERLAY.yAnchor.get();
        final int xOffset = CLIENT_CONFIG.DIFFICULTY_OVERLAY.xOffset.get();
        final int yOffset = CLIENT_CONFIG.DIFFICULTY_OVERLAY.yOffset.get();
        
        final String difficultyText = builder.toString();
        
        X_POS = calcRenderPosX( xAnchor, gui.getBossOverlay(), width, font.width( difficultyText ), xOffset );
        Y_POS = calcRenderPosY( yAnchor, gui.getBossOverlay(), height, font.lineHeight, yOffset );
        
        guiGraphics.drawString( font, difficultyText, X_POS, Y_POS, getColorForDifficulty( difficulty ) );
        RenderSystem.setShaderColor( 1.0F, 1.0F, 1.0F, 1.0F );
    }
    
    
    /** @return True if the difficulty renderer is currently active and rendering difficulty text on the screen. */
    public static boolean isRendering() {
        return IS_RENDERING;
    }
    
    /** @return The given difficulty level as a formatted, translated string. */
    public static String getFormattedDifficulty( long difficulty ) {
        final int partialDifficulty = CapabilityHelper.getPartialScaledDifficulty( difficulty );
        difficulty = CapabilityHelper.divByDayLength( difficulty );
        String formattedDifficulty = difficulty > 0L ? (difficulty + "." + partialDifficulty) : "0.0";
        return DIFFICULTY.withArgs( formattedDifficulty ).getString();
    }
    
    /** @return The player's current difficulty multiplier as a formatted, translated string. */
    public static String getFormattedMultiplier( double multiplier ) {
        return DIFFICULTY_RATE.withArgs( (int) Math.ceil( multiplier * 100 ) + "%" ).getString();
    }
    
    /** @return The color to use when rendering the difficulty text. */
    public static int getColorForDifficulty( long difficulty ) {
        if( COLOR_THRESHOLD >= 0L && difficulty >= 0L ) {
            int colorIndex = Math.min( (int) (difficulty / (double) COLOR_THRESHOLD * COLORS.length), COLORS.length - 1 );
            return COLORS[colorIndex];
        }
        return COLORS[0];
    }
    
    /** @return The current X-position on the screen where difficulty text is being drawn. */
    public static int getPosX() {
        return X_POS;
    }
    
    /** @return The current Y-position on the screen where difficulty text is being drawn. */
    public static int getPosY() {
        return Y_POS;
    }
    
    /** @return Calculates and returns the GUI X-position to draw the difficulty level at. */
    private static int calcRenderPosX( CrustAnchor anchor, BossHealthOverlay bossHealthOverlay, int guiWidth, int stringWidth, int xOffset ) {
        if( anchor == null ) return 0;
        
        // Extra offset if boss bar is visible.
        if( !bossHealthOverlay.events.isEmpty() ) {
            if( CLIENT_CONFIG.DIFFICULTY_OVERLAY.stackBossBarXOffset.get() ) {
                xOffset += (CLIENT_CONFIG.DIFFICULTY_OVERLAY.bossBarXOffset.get() * bossHealthOverlay.events.size());
            }
            else
                xOffset += CLIENT_CONFIG.DIFFICULTY_OVERLAY.bossBarXOffset.get();
        }
        return switch( anchor ) {
            case CENTER -> (guiWidth / 2) - (stringWidth / 2) + xOffset;
            case RIGHT -> guiWidth - stringWidth + xOffset;
            default -> xOffset;
        };
    }
    
    /** @return Calculates and returns the GUI Y-position to draw the difficulty level at. */
    private static int calcRenderPosY( CrustAnchor anchor, BossHealthOverlay bossHealthOverlay, int guiHeight, int stringHeight, int yOffset ) {
        if( anchor == null ) return 0;
        
        // Extra offset if boss bar is visible.
        if( !bossHealthOverlay.events.isEmpty() ) {
            if( CLIENT_CONFIG.DIFFICULTY_OVERLAY.stackBossBarYOffset.get() ) {
                yOffset += (CLIENT_CONFIG.DIFFICULTY_OVERLAY.bossBarYOffset.get() * bossHealthOverlay.events.size());
            }
            else
                yOffset += CLIENT_CONFIG.DIFFICULTY_OVERLAY.bossBarYOffset.get();
        }
        return switch( anchor ) {
            case CENTER -> (guiHeight / 2) - (stringHeight / 2) + yOffset;
            case BOTTOM -> guiHeight - stringHeight + yOffset;
            default -> yOffset;
        };
    }
    
    /** @return True if the given display mode allows the difficulty overlay to render in its current state. */
    private static boolean shouldRender( IDifficultyOverlayHelper.DisplayMode displayMode ) {
        return switch( displayMode ) {
            case STATIC -> true;
            case KEY_HELD -> ApocalypseKeyBindings.TOGGLE_DIFFICULTY.isDown();
            case TOGGLE -> VISIBLE;
            case OFF -> false;
        };
    }
}