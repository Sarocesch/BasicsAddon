package fr.dynamx.addons.basics.client;

import fr.dynamx.addons.basics.BasicsAddon;
import net.minecraftforge.common.config.Config;
import net.minecraftforge.common.config.ConfigManager;
import net.minecraftforge.fml.client.event.ConfigChangedEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

@Config(modid = BasicsAddon.ID, category = "sound")
@Mod.EventBusSubscriber(modid = BasicsAddon.ID)
public class BasicsAddonConfig {

    @Config.RangeDouble(min = 0.0, max = 1.0)
    @Config.Name("Siren Volume")
    public static double sirenVolume = 1.0;

    @Config.Name("Fix Siren Volume")
    public static boolean fixSirenVolume = true;

    @Config.Name("Siren Doppler")
    public static boolean sirenDoppler = true;

    @Config.RangeDouble(min = 0.0, max = 5.0)
    @Config.Name("Siren Doppler Strength")
    public static double sirenDopplerStrength = 1.0;

    @Config.Comment("Share of the listener's own motion in the siren Doppler (1.0 = physical; cameras fly much faster than people walk)")
    @Config.RangeDouble(min = 0.0, max = 1.0)
    @Config.Name("Siren Doppler Listener")
    public static double sirenDopplerListener = 0.35;

    @Config.Name("Siren Detune")
    public static boolean sirenDetune = true;

    @Config.RangeDouble(min = 0.0, max = 3.0)
    @Config.Name("Siren Detune Strength")
    public static double sirenDetuneStrength = 1.0;

    @Config.Comment("Ticks the siren takes to die away after switching it off (0 = hard cut as before 1.0.23)")
    @Config.RangeInt(min = 0, max = 60)
    @Config.Name("Siren Fade Out Ticks")
    public static int sirenFadeOutTicks = 16;

    @Config.Comment("Once a second check that each siren really plays and restart it if the sound system dropped it")
    @Config.Name("Siren Restart")
    public static boolean sirenRestart = true;

    @Config.Comment("Stop every siren when the connection to the server is lost or the world is left, and never restart it there")
    @Config.Name("Siren Disconnect Stop")
    public static boolean sirenDisconnectStop = true;

    @Config.Name("Siren Crowd Volume")
    public static boolean sirenCrowdVolume = true;

    @Config.Comment("How many of the nearest sirens play at full volume (1.0.20 and older: 2)")
    @Config.RangeInt(min = 1, max = 8)
    @Config.Name("Siren Crowd Full")
    public static int sirenCrowdFull = 1;

    @Config.Comment("Volume factor for each further siren (0.4 in 1.0.20 and older)")
    @Config.RangeDouble(min = 0.05, max = 1.0)
    @Config.Name("Siren Crowd Falloff")
    public static double sirenCrowdFalloff = 0.35;

    @SubscribeEvent
    public static void onConfigChanged(ConfigChangedEvent.OnConfigChangedEvent event) {
        if (event.getModID().equals(BasicsAddon.ID)) {
            ConfigManager.sync(BasicsAddon.ID, Config.Type.INSTANCE);
        }
    }
}
