package com.lowdragmc.photon.command;

import com.lowdragmc.lowdraglib2.LDLib2;
import com.lowdragmc.photon.client.fx.FXHelper;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import net.minecraft.commands.arguments.IdentifierArgument;
import net.minecraft.commands.arguments.SerializableArgument;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.resources.Identifier;

import java.util.Collection;
import java.util.concurrent.CompletableFuture;

/**
 * An effect's location, suggesting those the client can play. Read back with {@link IdentifierArgument#getId}.
 */
public final class FxLocationArgument implements SerializableArgument.ContextFree<Identifier> {
    private static final FxLocationArgument INSTANCE = new FxLocationArgument();
    public static final SerializableArgument.Type<FxLocationArgument> TYPE = SerializableArgument.singletonType(INSTANCE);

    private FxLocationArgument() {
    }

    public static ArgumentType<Identifier> fxLocation() {
        return INSTANCE.toBrigadier();
    }

    @Override
    public SerializableArgument.Type<FxLocationArgument> type() {
        return TYPE;
    }

    @Override
    public Identifier parse(StringReader reader) throws CommandSyntaxException {
        return Identifier.read(reader);
    }

    @Override
    public CompletableFuture<Suggestions> listSuggestions(CommandContext<? extends SuggestionContext> context, SuggestionsBuilder builder) {
        if (LDLib2.isClient()) {
            // the cached listing, not a fresh walk of every pack: this runs on every character typed
            return SuggestionContext.suggestResource(FXHelper.listAllFX(), builder);
        }
        return Suggestions.empty();
    }

    @Override
    public Collection<String> getExamples() {
        return IdentifierArgument.INSTANCE.getExamples();
    }
}
