package dev.loomstudio;

import com.mojang.brigadier.CommandDispatcher;
import dev.loomstudio.core.BannerColor;
import dev.loomstudio.core.BannerDesign;
import dev.loomstudio.core.BannerLibrary;
import dev.loomstudio.core.BannerProject;
import dev.loomstudio.core.GiveCommandExport;
import dev.loomstudio.core.PatternLayer;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.commands.GiveCommand;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.flag.FeatureFlagSet;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class GiveCommandSyntaxTest {

    @TempDir
    Path temp;

    @Test
    void parsesGeneratedChestCommand() throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        RegistryAccess.Frozen registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        CommandBuildContext buildContext = CommandBuildContext.simple(registries, FeatureFlagSet.of());
        CommandDispatcher<CommandSourceStack> dispatcher = new CommandDispatcher<>();
        GiveCommand.register(dispatcher, buildContext);

        BannerDesign design = new BannerDesign(BannerColor.YELLOW,
            List.of(new PatternLayer(7, BannerColor.GRAY)));
        Map<BannerProject.Cell, BannerDesign> cells = new LinkedHashMap<>();
        cells.put(new BannerProject.Cell(0, 0), design);
        BannerLibrary library = new BannerLibrary(temp.resolve("library.json"));
        library.addProject("测试", new BannerProject("测试", 1, 1, cells));
        String command = GiveCommandExport.generate(library.entries()).text().replaceFirst("^/", "");
        System.out.println("GIVE_COMMAND=" + command);
        CommandSourceStack source = makeSource();
        dispatcher.parse(command, source);
    }

    @Test
    void parsesDirectSingleBannerCommand() throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        RegistryAccess.Frozen registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        CommandBuildContext buildContext = CommandBuildContext.simple(registries, FeatureFlagSet.of());
        CommandDispatcher<CommandSourceStack> dispatcher = new CommandDispatcher<>();
        GiveCommand.register(dispatcher, buildContext);

        BannerDesign design = new BannerDesign(BannerColor.WHITE,
            List.of(new PatternLayer(1, BannerColor.RED)));
        BannerLibrary library = new BannerLibrary(temp.resolve("single.json"));
        library.add("单旗", design);
        String command = GiveCommandExport.generate(library.entries()).text().replaceFirst("^/", "");
        System.out.println("DIRECT_GIVE_COMMAND=" + command);
        dispatcher.parse(command, makeSource());
    }

    private static CommandSourceStack makeSource() throws Exception {
        Class<?> type = CommandSourceStack.class;
        for (var ctor : type.getConstructors()) {
            Class<?>[] types = ctor.getParameterTypes();
            if (types.length < 7) {
                continue;
            }
            Object[] args = new Object[types.length];
            for (int i = 0; i < types.length; i++) {
                Class<?> p = types[i];
                if (p == CommandSource.class) {
                    args[i] = CommandSource.NULL;
                } else if (p == Vec3.class) {
                    args[i] = Vec3.ZERO;
                } else if (p == Vec2.class) {
                    args[i] = Vec2.ZERO;
                } else if (p == PermissionSet.class) {
                    args[i] = PermissionSet.ALL_PERMISSIONS;
                } else if (Component.class.isAssignableFrom(p)) {
                    args[i] = Component.empty();
                } else if (p == boolean.class) {
                    args[i] = false;
                } else if (p == int.class) {
                    args[i] = 0;
                } else {
                    args[i] = null;
                }
            }
            try {
                return (CommandSourceStack) ctor.newInstance(args);
            } catch (ReflectiveOperationException ignored) {
            }
        }
        throw new IllegalStateException("Cannot create CommandSourceStack");
    }
}
