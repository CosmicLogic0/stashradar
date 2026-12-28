package com.cosmiclogic.stashradar.command;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.minecraft.commands.CommandSourceStack;




import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;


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














    static ArgumentType<String> word() { return StringArgumentType.word(); }
    static ArgumentType<String> quoted() { return StringArgumentType.string(); }
    static ArgumentType<String> greedy() { return StringArgumentType.greedyString(); }
    static ArgumentType<Integer> number(int min, int max) { return IntegerArgumentType.integer(min, max); }
    static String text(CommandContext<?> ctx, String name) { return StringArgumentType.getString(ctx, name); }
    static int number(CommandContext<?> ctx, String name) { return IntegerArgumentType.getInteger(ctx, name); }

    static SuggestionProvider<CommandSourceStack> suggest(Function<CommandContext<?>, List<String>> values) {
        return (ctx, builder) -> net.minecraft.commands.SharedSuggestionProvider.suggest(values.apply(ctx), builder);
    }


    /** Who may use a command: a fixed level (0 everyone ... 4 console). */
    static Predicate<CommandSourceStack> needs(int level) {




        return src -> Text.op(src, level);

    }
}
