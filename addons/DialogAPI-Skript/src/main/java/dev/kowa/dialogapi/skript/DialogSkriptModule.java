package dev.kowa.dialogapi.skript;

import ch.njol.skript.classes.ClassInfo;
import ch.njol.skript.classes.Parser;
import ch.njol.skript.lang.ParseContext;
import ch.njol.skript.lang.util.SimpleEvent;
import ch.njol.skript.registrations.Classes;
import dev.kowa.dialogapi.api.DialogClickEvent;
import dev.kowa.dialogapi.api.DialogCloseEvent;
import dev.kowa.dialogapi.api.DialogOpenEvent;
import dev.kowa.dialogapi.api.DialogPackStatusEvent;
import dev.kowa.dialogapi.skript.elements.conditions.*;
import dev.kowa.dialogapi.skript.elements.effects.*;
import dev.kowa.dialogapi.skript.elements.expressions.*;
import dev.kowa.dialogapi.skript.model.ScriptMenu;
import org.bukkit.entity.Player;
import org.skriptlang.skript.addon.HierarchicalAddonModule;
import org.skriptlang.skript.addon.SkriptAddon;
import org.skriptlang.skript.bukkit.lang.eventvalue.EventValue;
import org.skriptlang.skript.bukkit.lang.eventvalue.EventValueRegistry;
import org.skriptlang.skript.bukkit.registration.BukkitSyntaxInfos;
import org.skriptlang.skript.registration.SyntaxRegistry;

/** Registers the DialogAPI Skript types, events, conditions, effects, and expressions. */
public final class DialogSkriptModule extends HierarchicalAddonModule {

    @Override
    public String name() { return "dialogapi"; }

    @Override
    protected void initSelf(SkriptAddon addon) {
        Classes.registerClass(new ClassInfo<>(ScriptMenu.class, "dialogapimenu")
            .user("dialogapi ?menus?")
            .name("DialogAPI Menu")
            .description("A menu definition built in Skript and registered with DialogAPI.")
            .usage("a new dialogapi menu named \"shop\" with width 320 and height 160")
            .since("1.0.0")
            .parser(new Parser<>() {
                @Override
                public boolean canParse(ParseContext context) { return false; }

                @Override
                public String toString(ScriptMenu menu, int flags) {
                    return "dialogapi menu '" + menu.id() + "'";
                }

                @Override
                public String toVariableNameString(ScriptMenu menu) {
                    return "dialogapimenu:" + menu.id();
                }
            }));
    }

    @Override
    protected void loadSelf(SkriptAddon addon) {
        SyntaxRegistry registry = moduleRegistry(addon);
        EventValueRegistry eventValues = addon.registry(EventValueRegistry.class);

        ExprNewDialogMenu.register(registry);
        ExprDialogMenuIds.register(registry);
        ExprDialogActiveMenu.register(registry);
        ExprDialogViewport.register(registry);
        ExprDialogTheme.register(registry);
        ExprDialogThemes.register(registry);
        ExprDialogState.register(registry);
        ExprDialogPackInfo.register(registry);
        ExprDialogPackMetrics.register(registry);

        CondDialogApiAvailable.register(registry);
        CondDialogPackReady.register(registry);
        CondDialogPackLoaded.register(registry);
        CondDialogMenuExists.register(registry);

        EffRegisterDialogMenu.register(registry);
        EffAddRoundedSprite.register(registry);
        EffAddSolidSprite.register(registry);
        EffAddSpriteElement.register(registry);
        EffAddTextElement.register(registry);
        EffAddBarElement.register(registry);
        EffAddHitboxElement.register(registry);
        EffSetMenuRefreshTicks.register(registry);
        EffSetMenuHideFooter.register(registry);
        EffSetMenuStateDefault.register(registry);
        EffOpenDialogMenu.register(registry);
        EffCloseDialogMenu.register(registry);
        EffRefreshDialogMenu.register(registry);
        EffSetDialogState.register(registry);
        EffSetDialogViewport.register(registry);
        EffSetDialogTheme.register(registry);
        EffDeleteDialogState.register(registry);
        EffSendDialogPack.register(registry);
        EffPackControl.register(registry);
        EffRegisterSpriteAsset.register(registry);
        EffRegisterIconSheetAsset.register(registry);
        EffRegisterAnimatedStripAsset.register(registry);
        EffRegisterRawAsset.register(registry);

        registerEvents(registry);
        registerEventValues(eventValues);
    }

    private static void registerEvents(SyntaxRegistry registry) {
        registry.register(BukkitSyntaxInfos.Event.KEY, BukkitSyntaxInfos.Event.builder(SimpleEvent.class, "DialogAPI Click")
            .addEvent(DialogClickEvent.class)
            .addPatterns("dialogapi [menu] click", "click on [a] dialogapi menu")
            .supplier(SimpleEvent::new)
            .build());
        registry.register(BukkitSyntaxInfos.Event.KEY, BukkitSyntaxInfos.Event.builder(SimpleEvent.class, "DialogAPI Open")
            .addEvent(DialogOpenEvent.class)
            .addPatterns("dialogapi [menu] open[ing]", "dialogapi menu opens")
            .supplier(SimpleEvent::new)
            .build());
        registry.register(BukkitSyntaxInfos.Event.KEY, BukkitSyntaxInfos.Event.builder(SimpleEvent.class, "DialogAPI Close")
            .addEvent(DialogCloseEvent.class)
            .addPatterns("dialogapi [menu] clos(e|ing)", "dialogapi menu closes")
            .supplier(SimpleEvent::new)
            .build());
        registry.register(BukkitSyntaxInfos.Event.KEY, BukkitSyntaxInfos.Event.builder(SimpleEvent.class, "DialogAPI Pack Status")
            .addEvent(DialogPackStatusEvent.class)
            .addPatterns("dialogapi [resource] pack status", "dialogapi [resource] pack (response|result)")
            .supplier(SimpleEvent::new)
            .build());
    }

    private static void registerEventValues(EventValueRegistry registry) {
        registry.register(EventValue.simple(DialogClickEvent.class, Player.class, DialogClickEvent::getPlayer));
        registry.register(EventValue.builder(DialogClickEvent.class, String.class)
            .patterns("menu").getter(DialogClickEvent::getMenuId).build());
        registry.register(EventValue.builder(DialogClickEvent.class, String.class)
            .patterns("action").getter(DialogClickEvent::getAction).build());

        registry.register(EventValue.simple(DialogOpenEvent.class, Player.class, DialogOpenEvent::getPlayer));
        registry.register(EventValue.builder(DialogOpenEvent.class, String.class)
            .patterns("menu").getter(DialogOpenEvent::getMenuId).build());

        registry.register(EventValue.simple(DialogCloseEvent.class, Player.class, DialogCloseEvent::getPlayer));
        registry.register(EventValue.builder(DialogCloseEvent.class, String.class)
            .patterns("menu").getter(DialogCloseEvent::getMenuId).build());

        registry.register(EventValue.simple(DialogPackStatusEvent.class, Player.class, DialogPackStatusEvent::getPlayer));
        registry.register(EventValue.builder(DialogPackStatusEvent.class, String.class)
            .patterns("status")
            .getter(event -> event.getStatus().name().toLowerCase(java.util.Locale.ROOT))
            .build());
        registry.register(EventValue.builder(DialogPackStatusEvent.class, Boolean.class)
            .patterns("loaded")
            .getter(DialogPackStatusEvent::isLoaded)
            .build());
    }
}
