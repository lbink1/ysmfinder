package com.example.ysmfinder.client;

import com.example.ysmfinder.YsmFinderMod;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Optional;

@EventBusSubscriber(modid = YsmFinderMod.MODID, bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
public class YsmFinderClient {
    private static YsmModelInspector.ModelSnapshot lastSelectedInGui = null;

    private static boolean isYsmMainOrPreviewScreen(Screen screen) {
        if (screen == null) return false;
        String name = screen.getClass().getName();
        return name.equals("com.elfmcys.yesstevemodel.O0o0Oo0Oo0Ooo0oO000o0OOO")
                || name.equals("com.elfmcys.yesstevemodel.OoO0O0O00OO00oooO0OOOoOO");
    }

    @SubscribeEvent
    public static void onScreenInitPost(ScreenEvent.Init.Post event) {
        Screen screen = event.getScreen();
        if (!isYsmMainOrPreviewScreen(screen)) return;
        YsmModelInspector.ModelSnapshot snap = YsmModelInspector.extractFromPreviewScreen(screen);
        if (snap != null && !snap.modelId().isBlank()) {
            lastSelectedInGui = snap;
        }
    }

    @SubscribeEvent
    public static void onMousePressed(ScreenEvent.MouseButtonPressed.Pre event) {
        Screen screen = event.getScreen();
        if (!isYsmMainOrPreviewScreen(screen)) return;
        Optional<GuiEventListener> clicked = screen.getChildAt(event.getMouseX(), event.getMouseY());
        if (clicked.isPresent()) {
            YsmModelInspector.ModelSnapshot snap = YsmModelInspector.extractFromCardWidget(clicked.get());
            if (snap != null && !snap.modelId().isBlank()) {
                lastSelectedInGui = snap;
            }
        }
    }

    @SubscribeEvent
    public static void onRegisterClientCommands(RegisterClientCommandsEvent event) {
        var root = Commands.literal("ysmid")
                .executes(ctx -> {
                    runInspectCurrentModel();
                    return 1;
                })
                .then(Commands.literal("path")
                        .executes(ctx -> {
                            showSearchRoots();
                            return 1;
                        })
                        .then(Commands.argument("dir", StringArgumentType.greedyString())
                                .executes(ctx -> {
                                    String raw = StringArgumentType.getString(ctx, "dir");
                                    setCustomSearchDir(raw);
                                    return 1;
                                })));

        var node = event.getDispatcher().register(root);
        event.getDispatcher().register(Commands.literal("ysmfile").redirect(node).executes(ctx -> {
            runInspectCurrentModel();
            return 1;
        }));
    }

    private static void showSearchRoots() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        List<Path> roots = YsmFileLocator.getSearchRoots();
        mc.player.sendSystemMessage(Component.literal("§b[YSM查询] 当前扫描的模型根目录："));
        if (roots.isEmpty()) {
            mc.player.sendSystemMessage(Component.literal("§e  (未检测到默认目录，请用 /ysmid path <文件夹完整路径> 手动指定)"));
        } else {
            for (Path r : roots) {
                mc.player.sendSystemMessage(Component.literal("§7  - §f" + r.toString()));
            }
        }
    }

    private static void setCustomSearchDir(String rawPath) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        String cleaned = rawPath == null ? "" : rawPath.trim();
        if ((cleaned.startsWith("\"") && cleaned.endsWith("\"")) || (cleaned.startsWith("'") && cleaned.endsWith("'"))) {
            cleaned = cleaned.substring(1, cleaned.length() - 1).trim();
        }
        try {
            Path p = Paths.get(cleaned);
            if (!Files.isDirectory(p)) {
                mc.player.sendSystemMessage(Component.literal("§c[YSM查询] 路径不存在或不是文件夹：" + cleaned));
                return;
            }
            YsmFileLocator.saveCustomSearchDir(p.toAbsolutePath().normalize().toString());
            mc.player.sendSystemMessage(Component.literal("§a[YSM查询] 已保存自定义模型文件夹路径：§f" + p.toAbsolutePath().normalize()));
        } catch (Throwable e) {
            mc.player.sendSystemMessage(Component.literal("§c[YSM查询] 路径格式无效：" + cleaned));
        }
    }

    private static void runInspectCurrentModel() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;

        YsmModelInspector.ModelSnapshot equipped = YsmModelInspector.getEquippedModel(mc.player);
        String modelId = equipped.modelId();
        String texId = equipped.textureId();
        String displayName = "";

        if ((modelId == null || modelId.isBlank()) && lastSelectedInGui != null) {
            modelId = lastSelectedInGui.modelId();
            texId = lastSelectedInGui.textureId();
            displayName = lastSelectedInGui.displayName();
        } else if (lastSelectedInGui != null && modelId != null && modelId.equalsIgnoreCase(lastSelectedInGui.modelId())) {
            displayName = lastSelectedInGui.displayName();
        }

        if (modelId == null || modelId.isBlank()) {
            mc.player.sendSystemMessage(Component.literal("§c[YSM查询] 未读取到当前 YSM 模型信息，请确认已安装 YSM 2.6.5。"));
            return;
        }

        mc.player.sendSystemMessage(Component.literal("§b========== 当前 YSM 模型信息 =========="));

        MutableComponent idLine = Component.literal("§e模型 ID: §f" + modelId + " ")
                .append(makeCopyButton("[复制ID]", modelId, "点击复制模型 ID"));
        mc.player.sendSystemMessage(idLine);

        if (texId != null && !texId.isBlank()) {
            mc.player.sendSystemMessage(Component.literal("§e贴图 ID: §f" + texId));
        }
        if (displayName != null && !displayName.isBlank() && !displayName.equals(modelId)) {
            mc.player.sendSystemMessage(Component.literal("§e显示名称: §f" + displayName));
        }

        if (YsmFileLocator.isBuiltinModel(modelId)) {
            mc.player.sendSystemMessage(Component.literal("§7文件位置: §a[YSM 内置模型，打包在 YSM 模组 jar 内]"));
            return;
        }

        List<Path> matches = YsmFileLocator.locateModelFiles(modelId, displayName);
        if (matches.isEmpty()) {
            mc.player.sendSystemMessage(Component.literal("§c未在默认目录中找到对应文件。"));
            mc.player.sendSystemMessage(Component.literal("§7如果你改过 YSM 模型文件夹位置，请先执行：§f/ysmid path <你的模型文件夹路径>"));
            return;
        }

        for (Path match : matches) {
            String fileName = match.getFileName().toString();
            String fullPath = match.toAbsolutePath().normalize().toString();
            String parentDir = match.getParent() != null ? match.getParent().toAbsolutePath().normalize().toString() : fullPath;
            String typeTag = Files.isDirectory(match) ? "[文件夹]" : "[文件]";

            MutableComponent fileLine = Component.literal("§a找到" + typeTag + ": §f§l" + fileName + " ")
                    .append(makeCopyButton("[复制文件名]", fileName, "点击复制文件名：" + fileName))
                    .append(Component.literal(" "))
                    .append(makeOpenFolderButton("[打开目录]", parentDir));
            mc.player.sendSystemMessage(fileLine);

            MutableComponent pathLine = Component.literal("§7完整路径: §f" + fullPath + " ")
                    .append(makeCopyButton("[复制路径]", fullPath, "点击复制完整路径"));
            mc.player.sendSystemMessage(pathLine);
        }
    }

    private static MutableComponent makeCopyButton(String label, String textToCopy, String tooltip) {
        return Component.literal("§b" + label).setStyle(
                Style.EMPTY
                        .withClickEvent(new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, textToCopy))
                        .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(tooltip)))
        );
    }

    private static MutableComponent makeOpenFolderButton(String label, String folderPath) {
        return Component.literal("§a" + label).setStyle(
                Style.EMPTY
                        .withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_FILE, folderPath))
                        .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal("点击在资源管理器中打开所在文件夹")))
        );
    }
}
