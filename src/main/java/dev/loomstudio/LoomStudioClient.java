package dev.loomstudio;

import net.fabricmc.api.ClientModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** LoomStudio 客户端入口（织布机界面替换由 GuiMixin 完成）。 */
public class LoomStudioClient implements ClientModInitializer {

    public static final String MOD_ID = "loomstudio";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitializeClient() {
        LOGGER.info("[LoomStudio] 织布工坊已加载");
    }
}
