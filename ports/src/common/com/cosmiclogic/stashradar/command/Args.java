package com.cosmiclogic.stashradar.command;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.minecraft.commands.CommandSourceStack;
//#if MC >= 26.4
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.StringArgument;
//#else
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
//#endif

import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Command arguments, suggestions and permission checks on every version. Since 26.4 Minecraft saves the command
 * tree as data, so it only takes its own argument, suggestion and permission types (anything else fails when a
 * world loads).
 */
final class Args {

    private Args() {
    }

    //#if MC >= 26.4
    static ArgumentType<String> word() { return StringArgument.word(); }
    static ArgumentType<String> quoted() { return StringArgument.string(); }
    static ArgumentType<String> greedy() { return StringArgument.greedyString(); }
    static ArgumentType<Integer> number(int min, int max) { return IntegerArgument.integer(min, max); }
    static String text(CommandContext<?> ctx, String name) { return StringArgument.getString(ctx, name); }
    static int number(CommandContext<?> ctx, String name) { return IntegerArgument.getInteger(ctx, name); }

    static SuggestionProvider<CommandSourceStack> suggest(Function<CommandContext<?>, List<String>> values) {
        return net.minecraft.commands.suggestions.SuggestionProviders.serverOnly(
                (server, ctx, builder) -> net.minecraft.commands.suggestions.SuggestionContext.suggest(values.apply(ctx), builder));
    }
    //#else
    static ArgumentType<String> word() { return StringArgumentType.word(); }
    static ArgumentType<String> quoted() { return StringArgumentType.string(); }
    static ArgumentType<String> greedy() { return StringArgumentType.greedyString(); }
    static ArgumentType<Integer> number(int min, int max) { return IntegerArgumentType.integer(min, max); }
    static String text(CommandContext<?> ctx, String name) { return StringArgumentType.getString(ctx, name); }
    static int number(CommandContext<?> ctx, String name) { return IntegerArgumentType.getInteger(ctx, name); }

    static SuggestionProvider<CommandSourceStack> suggest(Function<CommandContext<?>, List<String>> values) {
        return (ctx, builder) -> net.minecraft.commands.SharedSuggestionProvider.suggest(values.apply(ctx), builder);
    }
    //#endif

    /** Who may use a command: a fixed level (0 everyone ... 4 console). */
    static Predicate<CommandSourceStack> needs(int level) {
        //#if MC >= 26.4
        return net.minecraft.commands.Commands.hasPermission(new net.minecraft.server.permissions.PermissionCheck.Require(
                new net.minecraft.server.permissions.Permission.HasCommandLevel(net.minecraft.server.permissions.PermissionLevel.byId(level))));
        //#else
        return src -> Text.op(src, level);
        //#endif
    }
}
