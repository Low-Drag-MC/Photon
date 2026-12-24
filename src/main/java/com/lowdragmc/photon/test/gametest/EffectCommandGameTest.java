package com.lowdragmc.photon.test.gametest;

import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.ServerCommands;
import com.lowdragmc.photon.client.fx.EntityEffectExecutor;
import com.lowdragmc.photon.command.BlockEffectCommand;
import com.lowdragmc.photon.command.EffectCommand;
import com.lowdragmc.photon.command.EffectSectionCommand;
import com.lowdragmc.photon.command.EntityEffectCommand;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.tree.CommandNode;
import io.netty.buffer.Unpooled;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.ParseContext;
import net.minecraft.commands.SuggestionBox;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.game.ClientboundCommandsPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;

import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

/**
 * {@code /photon fx} on the server side: every form parses and runs for both targets, a client can rebuild the command
 * tree, and the payloads decode back to the bytes they were sent as. This does not prove the commands stay clear of
 * client classes: the dev dedicated dist has them on its classpath. The payload classes keep them out by construction
 * (only their nested {@code Client} names any).
 */
public final class EffectCommandGameTest {

    private static final String EFFECT_COMMAND_RUNS = "fx_command_runs";
    private static final String COMMAND_TREE_ROUND_TRIP = "fx_command_tree_round_trip";
    private static final String EFFECT_PAYLOAD_ROUND_TRIP = "fx_payload_round_trip";
    private static final String SECTION_COMMAND_RUNS = "fx_section_command_runs";
    private static final String SECTION_PAYLOAD_ROUND_TRIP = "fx_section_payload_round_trip";
    private static final Identifier EFFECT = Photon.id("gametest/effect");

    private EffectCommandGameTest() {}

    public static void registerFunctions() {
        PhotonGameTests.registerFunction(EFFECT_COMMAND_RUNS, helper -> {
            var block = blockTarget(helper);
            var entity = entityTarget(helper);
            for (var target : List.of(block, entity)) {
                for (var arguments : List.of("", " 0 1.5 0", " 0 1.5 0 0 45 0", " 0 1.5 0 0 45 0 20 true false",
                        " 0 1.5 0 0 45 0 1 2 1", " 0 1.5 0 0 45 0 1 2 1 20 true false")) {
                    run(helper, "photon fx " + EFFECT + " " + target + arguments);
                }
                for (var arguments : List.of("", " true", " true " + EFFECT)) {
                    run(helper, "photon fx remove " + target + arguments);
                }
            }
            run(helper, "photon fx " + EFFECT + " " + block + " 0 1.5 0 0 45 0 20 true false true");
            run(helper, "photon fx " + EFFECT + " " + block + " 0 1.5 0 0 45 0 1 2 1 20 true false true");
            var all = "photon fx " + EFFECT + " " + entity + " 0 1.5 0 0 45 0 1 2 1 20 true false ";
            for (var rotate : List.of("none", "forward", "look", "xrot")) {
                run(helper, all + rotate);
            }
            refuse(helper, all + "sideways");
            refuse(helper, "photon fx Not:An:Id " + block);
            helper.succeed();
        });

        // an integrated server hands its client the tree unencoded: only this covers a dedicated one
        PhotonGameTests.registerFunction(COMMAND_TREE_ROUND_TRIP, helper -> {
            var dispatcher = new CommandDispatcher<CommandSourceStack>();
            ServerCommands.createServerCommands().forEach(dispatcher::register);
            var buf = new FriendlyByteBuf(Unpooled.buffer());
            ClientboundCommandsPacket.STREAM_CODEC.encode(buf, new ClientboundCommandsPacket(dispatcher.getRoot(),
                    new ClientboundCommandsPacket.NodeInspector<CommandSourceStack>() {
                        @Override
                        public boolean isExecutable(CommandNode<? extends CommandSourceStack> node) {
                            return node.getCommand() != null;
                        }

                        @Override
                        public boolean isRestricted(CommandNode<? extends CommandSourceStack> node) {
                            return false;
                        }
                    }));
            var client = new CommandDispatcher<>(ClientboundCommandsPacket.STREAM_CODEC.decode(buf)
                    .getRoot(SuggestionBox.COMMAND_NODE_BUILDER));
            helper.assertFalse(buf.isReadable(), "the command tree left bytes unread");
            for (var path : List.of(List.of("photon", "fx", "location"),
                    List.of("photon", "fx", "location", "entity", "entities", "offset", "rotation", "scale", "delay",
                            "force death", "allow multi", "auto rotate"))) {
                var sent = dispatcher.findNode(path);
                var received = client.findNode(path);
                helper.assertTrue(received != null && received.getExamples().equals(sent.getExamples()),
                        "the client does not know the argument " + path);
            }
            helper.succeed();
        });

        PhotonGameTests.registerFunction(EFFECT_PAYLOAD_ROUND_TRIP, helper -> {
            var registries = helper.getLevel().registryAccess();
            var block = fill(new BlockEffectCommand());
            block.setPos(new BlockPos(12, -40, 7));
            block.setCheckState(true);
            var sent = new RegistryFriendlyByteBuf(Unpooled.buffer(), registries);
            BlockEffectCommand.CODEC.encode(sent, block);
            assertRoundTrip(helper, sent, BlockEffectCommand.CODEC);

            var entity = fill(new EntityEffectCommand());
            entity.setEntities(List.of(helper.spawn(EntityTypes.ARMOR_STAND, BlockPos.ZERO.above())));
            entity.setAutoRotate(EntityEffectExecutor.AutoRotate.XROT);
            sent = new RegistryFriendlyByteBuf(Unpooled.buffer(), registries);
            EntityEffectCommand.CODEC.encode(sent, entity);
            EntityEffectCommand.CODEC.decode(sent);
            helper.assertFalse(sent.isReadable(), "the entity payload left bytes unread");
            helper.succeed();
        });

        PhotonGameTests.registerFunction(SECTION_COMMAND_RUNS, helper -> {
            var actions = List.of("jump Idle", "jump \"Two words\"", "queue Idle", "advance", "release");
            for (var target : List.of(blockTarget(helper), entityTarget(helper))) {
                for (var action : actions) {
                    for (var location : List.of("", " " + EFFECT)) {
                        run(helper, "photon fx section " + target + " " + action + location);
                    }
                }
            }
            helper.succeed();
        });

        PhotonGameTests.registerFunction(SECTION_PAYLOAD_ROUND_TRIP, helper -> {
            var registries = helper.getLevel().registryAccess();
            List<Consumer<RegistryFriendlyByteBuf>> payloads = List.of(
                    buf -> {
                        buf.writeBoolean(true);
                        buf.writeBlockPos(new BlockPos(12, -40, 7));
                        buf.writeEnum(EffectSectionCommand.Action.QUEUE);
                        buf.writeUtf("Idle \"loop\"");
                        buf.writeBoolean(true);
                        buf.writeIdentifier(EFFECT);
                    },
                    buf -> {
                        buf.writeBoolean(false);
                        buf.writeVarIntArray(new int[]{3, 70000});
                        buf.writeEnum(EffectSectionCommand.Action.ADVANCE);
                        buf.writeUtf("");
                        buf.writeBoolean(false);
                    });
            for (var write : payloads) {
                var sent = new RegistryFriendlyByteBuf(Unpooled.buffer(), registries);
                write.accept(sent);
                assertRoundTrip(helper, sent, EffectSectionCommand.CODEC);
            }
            helper.succeed();
        });
    }

    private static String blockTarget(GameTestHelper helper) {
        var pos = helper.absolutePos(BlockPos.ZERO);
        return "block " + pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }

    private static String entityTarget(GameTestHelper helper) {
        return "entity " + helper.spawn(EntityTypes.ARMOR_STAND, BlockPos.ZERO.above()).getUUID();
    }

    private static <T extends EffectCommand> T fill(T command) {
        command.setLocation(EFFECT);
        command.setOffset(new Vec3(0, 1.5, 0));
        command.setRotation(new Vec3(0, 45, 0));
        command.setScale(new Vec3(1, 2, 1));
        command.setDelay(20);
        command.setForcedDeath(true);
        return command;
    }

    private static int execute(GameTestHelper helper, String command) throws CommandSyntaxException {
        var level = helper.getLevel();
        var source = level.getServer().createCommandSourceStack().withLevel(level).withSuppressedOutput();
        return level.getServer().getCommands().parseBox().parse(command, ParseContext.of(source)).unpack()
                .executeAll(source, (context, success, value) -> {
                });
    }

    private static void run(GameTestHelper helper, String command) {
        try {
            helper.assertValueEqual(execute(helper, command), 1, "the result of /" + command);
        } catch (CommandSyntaxException e) {
            throw helper.assertionException("/" + command + " failed: " + e.getMessage());
        }
    }

    private static void refuse(GameTestHelper helper, String command) {
        try {
            execute(helper, command);
        } catch (CommandSyntaxException e) {
            return;
        }
        throw helper.assertionException("/" + command + " was accepted");
    }

    private static <T> void assertRoundTrip(GameTestHelper helper, RegistryFriendlyByteBuf sent,
                                            StreamCodec<RegistryFriendlyByteBuf, T> codec) {
        var expected = bytes(sent);
        var packet = codec.decode(sent);
        helper.assertFalse(sent.isReadable(), "the payload left bytes unread");
        var resent = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
        codec.encode(resent, packet);
        helper.assertTrue(Arrays.equals(expected, bytes(resent)), "the payload re-encodes as "
                + Arrays.toString(bytes(resent)) + ", not as " + Arrays.toString(expected));
    }

    /** The readable bytes, left unread. */
    private static byte[] bytes(RegistryFriendlyByteBuf buf) {
        var out = new byte[buf.readableBytes()];
        buf.getBytes(buf.readerIndex(), out);
        return out;
    }

    public static void register(RegisterGameTestsEvent event, Holder<TestEnvironmentDefinition<?>> environment) {
        var testData = PhotonGameTests.defaultTestData(environment);
        for (var test : List.of(EFFECT_COMMAND_RUNS, COMMAND_TREE_ROUND_TRIP, EFFECT_PAYLOAD_ROUND_TRIP,
                SECTION_COMMAND_RUNS, SECTION_PAYLOAD_ROUND_TRIP)) {
            PhotonGameTests.registerFunctionTest(event, test, testData);
        }
    }
}
