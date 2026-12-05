package com.lowdragmc.photon.client.gameobject.emitter.data.model;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.skin.AnimationClip;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.skin.MeshSkin;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.skin.Skeleton;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.skin.SkinnedModel;
import it.unimi.dsi.fastutil.floats.FloatArrayList;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;

/**
 * A glTF 2.0 reader for the geometry Photon actually renders — the same "small parser, no pipeline"
 * choice {@link ObjMeshParser} makes, for the same reason: the loaders that ship with Minecraft and
 * NeoForge are wired to the resource-pack/atlas bakery and cannot hand back raw runtime geometry.
 *
 * <p>Reads <b>.glb</b> (the single-file binary container) and <b>.gltf</b> whose buffers are inlined as
 * {@code data:} URIs. A {@code .gltf} pointing at a sibling {@code .bin} is rejected with a message
 * saying so, rather than silently producing an empty model.</p>
 *
 * <p>What it takes from the file: the default scene's node hierarchy (each node's {@code matrix} or
 * TRS, composed down the tree and baked into the vertices), every {@code TRIANGLES} primitive of every
 * mesh, and the {@code POSITION} / {@code NORMAL} / {@code TEXCOORD_0} / {@code TANGENT} attributes.
 * Materials, textures, cameras and morph targets are ignored — Photon has its own material system, and
 * the rest is not geometry.</p>
 *
 * <p><b>Skins and animations</b> are read by {@link #parseModel}. Two things differ for a skinned mesh,
 * both per spec: its node's own transform is ignored (the joint matrices carry it), and the joint
 * hierarchy is kept rather than baked, along with every ancestor of every joint. Morph-target
 * ({@code weights}) channels are skipped.</p>
 *
 * <p><b>Tangents.</b> glTF is the first format Photon reads that can carry them, and its convention is
 * already ours: {@code TANGENT} is a {@code vec4}, {@code xyz} the unit tangent and {@code w} the
 * bitangent handedness. A primitive that has them keeps them (baked through the node transform); one
 * that does not falls back to {@link MeshTangents}, which is what the glTF spec asks implementations
 * to do anyway. Mixing the two inside one file makes the whole mesh generate — see
 * {@link PhotonMesh.Builder}.</p>
 *
 * <p>Positions are used <b>raw</b> (no centering or unit conversion), matching the OBJ reader, so the
 * model's size and origin are what the author exported. glTF and Minecraft share a Y-up right-handed
 * convention, so no axis swizzle is applied. glTF's UV origin is already top-left like Minecraft's, so
 * unlike OBJ no V flip is needed — {@code flipV} exists only to rescue an odd export.</p>
 */
@OnlyIn(Dist.CLIENT)
public final class GltfMeshParser {

    private static final int GLB_MAGIC = 0x46546C67;      // "glTF", little-endian
    private static final int CHUNK_JSON = 0x4E4F534A;     // "JSON"
    private static final int CHUNK_BIN = 0x004E4942;      // "BIN\0"
    /** Malformed files can describe a node cycle; glTF forbids it, so bail rather than recurse forever. */
    private static final int MAX_NODE_DEPTH = 64;

    /** A rigid binding is one joint at full weight. */
    private static final float[] RIGID_WEIGHTS = {1f, 0f, 0f, 0f};

    private GltfMeshParser() {
    }

    public static PhotonMesh parse(InputStream in, boolean flipV) throws IOException {
        return parse(in.readAllBytes(), flipV);
    }

    /** Geometry only, for callers with no interest in how it might move. */
    static PhotonMesh parse(byte[] bytes, boolean flipV) throws IOException {
        return parseModel(bytes, flipV).mesh();
    }

    public static SkinnedModel parseModel(InputStream in, boolean flipV) throws IOException {
        return parseModel(in.readAllBytes(), flipV);
    }

    /** Package-visible for tests. */
    static SkinnedModel parseModel(byte[] bytes, boolean flipV) throws IOException {
        var buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        JsonObject root;
        byte[] glbBin = null;
        if (bytes.length >= 12 && buffer.getInt(0) == GLB_MAGIC) {
            var chunks = readGlbChunks(buffer, bytes.length);
            root = JsonParser.parseString(new String(chunks.json(), StandardCharsets.UTF_8)).getAsJsonObject();
            glbBin = chunks.bin();
        } else {
            root = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject();
        }
        return new Reader(root, glbBin, flipV).read();
    }

    private record GlbChunks(byte[] json, byte[] bin) {
    }

    /**
     * GLB is a 12-byte header (magic / version / total length) followed by length-prefixed chunks. Only
     * the first JSON chunk and the first BIN chunk are meaningful; anything else is an extension chunk
     * and is skipped, which is exactly what the spec tells readers to do.
     */
    private static GlbChunks readGlbChunks(ByteBuffer buffer, int length) throws IOException {
        int version = buffer.getInt(4);
        if (version != 2) {
            throw new IOException("unsupported glb version " + version + " (only glTF 2.0)");
        }
        byte[] json = null;
        byte[] bin = null;
        int offset = 12;
        while (offset + 8 <= length) {
            int chunkLength = buffer.getInt(offset);
            int chunkType = buffer.getInt(offset + 4);
            int dataStart = offset + 8;
            // `chunkLength > length - dataStart`, not `dataStart + chunkLength > length`: the latter
            // wraps negative for a huge chunkLength, letting a corrupt file through to a
            // `new byte[chunkLength]` OutOfMemoryError — an Error, which the loader's catch(Exception)
            // would not contain.
            if (chunkLength < 0 || chunkLength > length - dataStart) {
                throw new IOException("truncated glb chunk at offset " + offset);
            }
            if (chunkType == CHUNK_JSON && json == null) {
                json = new byte[chunkLength];
                buffer.get(dataStart, json);
            } else if (chunkType == CHUNK_BIN && bin == null) {
                bin = new byte[chunkLength];
                buffer.get(dataStart, bin);
            }
            offset = dataStart + chunkLength;
        }
        if (json == null) {
            throw new IOException("glb has no JSON chunk");
        }
        return new GlbChunks(json, bin);
    }

    /** One parse. Holds the decoded buffers so accessors can be read lazily as primitives need them. */
    private static final class Reader {
        private final JsonObject root;
        private final byte[] glbBin;
        private final boolean flipV;
        private final PhotonMesh.Builder builder = new PhotonMesh.Builder();
        private final List<byte[]> buffers = new ArrayList<>();

        // reused per triangle corner so a large mesh doesn't allocate per vertex; x,y,z,u,v,nx,ny,nz,
        // which is what PhotonMesh.Builder's fresh-vertex overloads take
        private final float[][] corner = new float[3][8];
        private final float[][] cornerTangent = new float[3][PhotonMesh.FLOATS_PER_TANGENT];
        private final Vector3f scratch = new Vector3f();
        /** Null until a file with a skin is read; a static model never allocates any of this. */
        @Nullable
        private Skeleton skeleton;
        @Nullable
        private Int2IntOpenHashMap jointSlotOfNode;
        /** Node -> the slot its unskinned-but-animated mesh binds to; see addRigidMeshJoints. */
        @Nullable
        private Int2IntOpenHashMap rigidSlotOfNode;
        private final IntArrayList skinJoints = new IntArrayList();
        private final FloatArrayList skinWeights = new FloatArrayList();

        Reader(JsonObject root, byte[] glbBin, boolean flipV) {
            this.root = root;
            this.glbBin = glbBin;
            this.flipV = flipV;
        }

        SkinnedModel read() throws IOException {
            decodeBuffers();
            var nodes = array("nodes");
            var roots = sceneRoots(nodes);
            buildSkeleton(nodes);
            for (int nodeIndex : roots) {
                visitNode(nodes, nodeIndex, new Matrix4f(), 0, -1);
            }
            var mesh = builder.build();
            if (skeleton == null) {
                return SkinnedModel.staticModel(mesh);
            }
            padSkinTo(mesh.vertexCount());
            // an animation-only file has no mesh and no skin, but its skeleton and clips are the point
            var skin = mesh.isEmpty() ? null
                    : new MeshSkin(skinJoints.toIntArray(), skinWeights.toFloatArray());
            return new SkinnedModel(mesh, skin, skeleton, readAnimations());
        }

        private List<Integer> sceneRoots(JsonArray nodes) {
            var scenes = array("scenes");
            var roots = new ArrayList<Integer>();
            int sceneIndex = root.has("scene") ? root.get("scene").getAsInt() : 0;
            if (sceneIndex >= 0 && sceneIndex < scenes.size()) {
                var sceneNodes = scenes.get(sceneIndex).getAsJsonObject().getAsJsonArray("nodes");
                if (sceneNodes != null) sceneNodes.forEach(n -> roots.add(n.getAsInt()));
            }
            if (roots.isEmpty()) {
                // No scene graph, an empty scene, or a `scene` index pointing past the array — all of
                // which used to yield an invisible model with nothing in the log. Fall back to every node
                // that nobody lists as a child, so the hierarchy is still walked exactly once.
                var children = new HashSet<Integer>();
                for (var node : nodes) {
                    var kids = node.getAsJsonObject().getAsJsonArray("children");
                    if (kids != null) kids.forEach(k -> children.add(k.getAsInt()));
                }
                for (int i = 0; i < nodes.size(); i++) {
                    if (!children.contains(i)) roots.add(i);
                }
            }
            return roots;
        }

        /** Walk the hierarchy, composing transforms so each primitive is emitted in scene space. */
        private void visitNode(JsonArray nodes, int index, Matrix4f parent, int depth, int inheritedSkin) {
            if (depth > MAX_NODE_DEPTH || index < 0 || index >= nodes.size()) return;
            var node = nodes.get(index).getAsJsonObject();
            var world = new Matrix4f(parent).mul(localTransform(node));
            if (node.has("mesh")) {
                int skin = node.has("skin") ? node.get("skin").getAsInt() : -1;
                int rigid = rigidSlotOfNode == null ? -1 : rigidSlotOfNode.get(index);
                // Both of these keep their vertices in LOCAL space and let a joint carry the placement:
                // for a skin because glTF 3.7.3 says the node's transform must be ignored, for a rigid
                // animated node because its transform is no longer a constant to bake.
                boolean posed = skin >= 0 || rigid >= 0;
                readMesh(node.get("mesh").getAsInt(), posed ? new Matrix4f() : world, skin, rigid);
            }
            var children = node.getAsJsonArray("children");
            if (children != null) {
                for (var child : children) {
                    visitNode(nodes, child.getAsInt(), world, depth + 1, inheritedSkin);
                }
            }
        }

        // ---- skeleton ----------------------------------------------------------------------------

        /**
         * Build the joint hierarchy before any geometry is read, so per-vertex joint indices resolve as
         * they are parsed. ⚠️ Every ancestor of a joint goes in too, joint or not: exporters park
         * armatures under a node carrying the up-axis conversion, and dropping it rotates the model.
         */
        private void buildSkeleton(JsonArray nodes) {
            var skins = array("skins");
            var animations = array("animations");
            if (skins.isEmpty() && animations.isEmpty()) return;

            int[] parentOf = new int[nodes.size()];
            Arrays.fill(parentOf, -1);
            for (int i = 0; i < nodes.size(); i++) {
                var children = nodes.get(i).getAsJsonObject().getAsJsonArray("children");
                if (children != null) {
                    for (var child : children) {
                        int c = child.getAsInt();
                        if (c >= 0 && c < parentOf.length) parentOf[c] = i;
                    }
                }
            }

            var builder = new Skeleton.Builder();
            var trs = new float[Skeleton.FLOATS_PER_TRS];
            for (var element : skins) {
                var joints = element.getAsJsonObject().getAsJsonArray("joints");
                if (joints == null) continue;
                for (var joint : joints) {
                    addJointChain(builder, nodes, parentOf, joint.getAsInt(), trs);
                }
            }
            var rigidNodes = addRigidMeshJoints(builder, nodes, parentOf, animations, trs);
            if (builder.jointCount() == 0) return;

            var sorted = new Skeleton[1];
            int[] remap = builder.sortInto(sorted);
            this.skeleton = sorted[0];
            this.jointSlotOfNode = new Int2IntOpenHashMap();
            this.jointSlotOfNode.defaultReturnValue(-1);
            for (int node = 0; node < nodes.size(); node++) {
                int slot = builder.slot(node);
                if (slot >= 0) jointSlotOfNode.put(node, remap[slot]);
            }
            if (!rigidNodes.isEmpty()) {
                this.rigidSlotOfNode = new Int2IntOpenHashMap();
                this.rigidSlotOfNode.defaultReturnValue(-1);
                for (int node : rigidNodes) {
                    int slot = builder.slot(rigidKey(node, nodes.size()));
                    if (slot >= 0) rigidSlotOfNode.put(node, remap[slot]);
                }
            }

            // per SKIN, so applied after the slots exist
            var affine = new float[Skeleton.FLOATS_PER_MATRIX];
            for (var element : skins) {
                var skin = element.getAsJsonObject();
                var joints = skin.getAsJsonArray("joints");
                if (joints == null || !skin.has("inverseBindMatrices")) continue;
                float[] matrices = readAccessor(skin.get("inverseBindMatrices").getAsInt(), 16);
                if (matrices == null) continue;
                for (int j = 0; j < joints.size() && (j + 1) * 16 <= matrices.length; j++) {
                    int slot = jointSlotOfNode.get(joints.get(j).getAsInt());
                    if (slot < 0) continue;
                    Skeleton.fromColumnMajor4x4(affine, 0, matrices, j * 16);
                    System.arraycopy(affine, 0, skeleton.inverseBind(),
                            slot * Skeleton.FLOATS_PER_MATRIX, Skeleton.FLOATS_PER_MATRIX);
                }
            }
        }

        /**
         * Give every animated mesh node that no skin covers a joint to hang from, so the existing skinning
         * path moves it — its transform stopped being a constant that could be baked into its vertices.
         *
         * <p>⚠️ The mesh binds to a CHILD slot with an identity local transform and an identity inverse
         * bind, not to the node's own joint: that joint may also be listed in a skin, and would then carry
         * that skin's inverse bind matrix.</p>
         *
         * @return the nodes that got one
         */
        private IntArrayList addRigidMeshJoints(Skeleton.Builder builder, JsonArray nodes, int[] parentOf,
                                                JsonArray animations, float[] trs) {
            var rigidNodes = new IntArrayList();
            var animated = animatedNodes(animations);
            if (animated.isEmpty()) return rigidNodes;
            var identity = new float[]{0, 0, 0, 0, 0, 0, 1, 1, 1, 1};
            for (int node = 0; node < nodes.size(); node++) {
                var json = nodes.get(node).getAsJsonObject();
                if (!json.has("mesh") || json.has("skin")) continue;
                if (!isAnimatedInTree(node, parentOf, animated)) continue;
                addJointChain(builder, nodes, parentOf, node, trs);
                builder.joint(rigidKey(node, nodes.size()), node, "rigid" + node, identity, 0);
                rigidNodes.add(node);
            }
            return rigidNodes;
        }

        /** Keys for the rigid binding slots, kept clear of the node indices they sit beside. */
        private static int rigidKey(int node, int nodeCount) {
            return nodeCount + node;
        }

        private java.util.Set<Integer> animatedNodes(JsonArray animations) {
            var animated = new HashSet<Integer>();
            for (var element : animations) {
                var channels = element.getAsJsonObject().getAsJsonArray("channels");
                if (channels == null) continue;
                for (var channel : channels) {
                    var target = channel.getAsJsonObject().getAsJsonObject("target");
                    if (target == null || !target.has("node") || !target.has("path")) continue;
                    var path = target.get("path").getAsString();
                    // `weights` is a morph target, which moves vertices rather than the node
                    if (path.equals("translation") || path.equals("rotation") || path.equals("scale")) {
                        animated.add(target.get("node").getAsInt());
                    }
                }
            }
            return animated;
        }

        /** A node moves if it or anything above it does. */
        private static boolean isAnimatedInTree(int node, int[] parentOf, java.util.Set<Integer> animated) {
            for (int depth = 0; node >= 0 && depth <= MAX_NODE_DEPTH; depth++) {
                if (animated.contains(node)) return true;
                node = parentOf[node];
            }
            return false;
        }

        private void addJointChain(Skeleton.Builder builder, JsonArray nodes, int[] parentOf, int node,
                                   float[] trs) {
            for (int depth = 0; node >= 0 && node < nodes.size() && depth <= MAX_NODE_DEPTH; depth++) {
                if (builder.has(node)) return; // this node and everything above it is already in
                var json = nodes.get(node).getAsJsonObject();
                nodeTrs(json, trs);
                int parent = parentOf[node];
                builder.joint(node, parent, json.has("name") ? json.get("name").getAsString() : "joint" + node,
                        trs, 0);
                node = parent;
            }
        }

        /** A node's local TRS; a full {@code matrix} is decomposed rather than rejected. */
        private static void nodeTrs(JsonObject node, float[] out) {
            if (node.has("matrix")) {
                var matrix = localTransform(node);
                var translation = matrix.getTranslation(new Vector3f());
                var rotation = matrix.getNormalizedRotation(new Quaternionf());
                var scale = matrix.getScale(new Vector3f());
                out[0] = translation.x;
                out[1] = translation.y;
                out[2] = translation.z;
                out[3] = rotation.x;
                out[4] = rotation.y;
                out[5] = rotation.z;
                out[6] = rotation.w;
                out[7] = scale.x;
                out[8] = scale.y;
                out[9] = scale.z;
                return;
            }
            var t = node.getAsJsonArray("translation");
            out[0] = t == null ? 0f : t.get(0).getAsFloat();
            out[1] = t == null ? 0f : t.get(1).getAsFloat();
            out[2] = t == null ? 0f : t.get(2).getAsFloat();
            var r = node.getAsJsonArray("rotation"); // glTF stores the quaternion as (x, y, z, w)
            out[3] = r == null ? 0f : r.get(0).getAsFloat();
            out[4] = r == null ? 0f : r.get(1).getAsFloat();
            out[5] = r == null ? 0f : r.get(2).getAsFloat();
            out[6] = r == null ? 1f : r.get(3).getAsFloat();
            var s = node.getAsJsonArray("scale");
            out[7] = s == null ? 1f : s.get(0).getAsFloat();
            out[8] = s == null ? 1f : s.get(1).getAsFloat();
            out[9] = s == null ? 1f : s.get(2).getAsFloat();
        }

        // ---- animations -------------------------------------------------------------------------

        private List<AnimationClip> readAnimations() {
            var animations = array("animations");
            var clips = new ArrayList<AnimationClip>();
            for (int i = 0; i < animations.size(); i++) {
                var animation = animations.get(i).getAsJsonObject();
                var channels = new ArrayList<AnimationClip.Channel>();
                var channelArray = animation.getAsJsonArray("channels");
                var samplers = animation.getAsJsonArray("samplers");
                if (channelArray != null && samplers != null) {
                    for (var element : channelArray) {
                        var channel = readChannel(element.getAsJsonObject(), samplers);
                        if (channel != null) channels.add(channel);
                    }
                }
                if (channels.isEmpty()) continue; // a clip that drives nothing we have is not a clip
                String name = animation.has("name") ? animation.get("name").getAsString() : "animation" + i;
                clips.add(new AnimationClip(name, channels));
            }
            return List.copyOf(clips);
        }

        @Nullable
        private AnimationClip.Channel readChannel(JsonObject channel, JsonArray samplers) {
            var target = channel.getAsJsonObject("target");
            if (target == null || !target.has("node") || !target.has("path")) return null;
            int slot = jointSlotOfNode == null ? -1 : jointSlotOfNode.get(target.get("node").getAsInt());
            if (slot < 0) return null; // a channel targeting a node no skin uses has nothing to move
            var path = switch (target.get("path").getAsString()) {
                case "translation" -> AnimationClip.Path.TRANSLATION;
                case "rotation" -> AnimationClip.Path.ROTATION;
                case "scale" -> AnimationClip.Path.SCALE;
                default -> null;
            };
            if (path == null) return null;

            if (!channel.has("sampler")) return null;
            int samplerIndex = channel.get("sampler").getAsInt();
            if (samplerIndex < 0 || samplerIndex >= samplers.size()) return null;
            var sampler = samplers.get(samplerIndex).getAsJsonObject();
            if (!sampler.has("input") || !sampler.has("output")) return null;

            var interpolation = switch (sampler.has("interpolation")
                    ? sampler.get("interpolation").getAsString() : "LINEAR") {
                case "STEP" -> AnimationClip.Interpolation.STEP;
                case "CUBICSPLINE" -> AnimationClip.Interpolation.CUBICSPLINE;
                default -> AnimationClip.Interpolation.LINEAR;
            };

            float[] times = readAccessor(sampler.get("input").getAsInt(), 1);
            int components = path == AnimationClip.Path.ROTATION ? 4 : 3;
            float[] values = readAccessor(sampler.get("output").getAsInt(), components);
            if (times == null || values == null || times.length == 0) return null;
            int expected = times.length * components
                    * (interpolation == AnimationClip.Interpolation.CUBICSPLINE ? 3 : 1);
            if (values.length < expected) return null; // a short read would sample garbage
            return new AnimationClip.Channel(slot, path, interpolation, times, values);
        }

        // ---- per-vertex skin bookkeeping ---------------------------------------------------------

        /** Pad with zero weights, which {@link MeshSkin} reads as rigid. Keeps the arrays aligned with
         *  the mesh's vertices when only some primitives are skinned. */
        private void padSkinTo(int vertexCount) {
            while (skinJoints.size() < vertexCount * MeshSkin.INFLUENCES) {
                skinJoints.add(0);
                skinWeights.add(0f);
            }
        }

        private void recordSkin(int vertex, int[] joints, float[] weights, int off) {
            padSkinTo(vertex);
            int at = vertex * MeshSkin.INFLUENCES;
            for (int i = 0; i < MeshSkin.INFLUENCES; i++) {
                if (skinJoints.size() <= at + i) {
                    skinJoints.add(joints[off + i]);
                    skinWeights.add(weights[off + i]);
                } else {
                    skinJoints.set(at + i, joints[off + i]);
                    skinWeights.set(at + i, weights[off + i]);
                }
            }
        }

        /** A node is either a full column-major {@code matrix} or a translation/rotation/scale triple. */
        private static Matrix4f localTransform(JsonObject node) {
            var m = node.has("matrix") ? node.getAsJsonArray("matrix") : null;
            if (m != null && m.size() >= 16) {
                var values = new float[16];
                for (int i = 0; i < 16; i++) values[i] = m.get(i).getAsFloat();
                return new Matrix4f().set(values);
            }
            // A short matrix array would zero-pad into a singular transform that collapses the node's
            // geometry to the origin. Identity leaves the model diagnosable instead.
            if (m != null) {
                return new Matrix4f();
            }
            var matrix = new Matrix4f();
            var t = node.getAsJsonArray("translation");
            if (t != null) {
                matrix.translate(t.get(0).getAsFloat(), t.get(1).getAsFloat(), t.get(2).getAsFloat());
            }
            var r = node.getAsJsonArray("rotation"); // glTF stores the quaternion as (x, y, z, w)
            if (r != null) {
                matrix.rotate(new Quaternionf(r.get(0).getAsFloat(), r.get(1).getAsFloat(),
                        r.get(2).getAsFloat(), r.get(3).getAsFloat()));
            }
            var s = node.getAsJsonArray("scale");
            if (s != null) {
                matrix.scale(s.get(0).getAsFloat(), s.get(1).getAsFloat(), s.get(2).getAsFloat());
            }
            return matrix;
        }

        private void readMesh(int meshIndex, Matrix4f world, int skinIndex, int rigidSlot) {
            var meshes = array("meshes");
            if (meshIndex < 0 || meshIndex >= meshes.size()) return;
            // skin-local joint index -> skeleton slot, resolved once per mesh rather than per vertex
            int[] jointSlots = skinJointSlots(skinIndex);
            float determinant = world.determinant3x3();
            // Normals need the inverse transpose (non-uniform scale skews them); tangents are plain
            // directions and use the matrix itself, per the glTF spec. A singular transform — a zero
            // scale axis, which is how exporters hide a node — makes the inverse transpose Inf/NaN, so
            // pass the file's own normals through untransformed rather than let NaN reach the VBO.
            var normalMatrix = Float.isFinite(determinant) && Math.abs(determinant) > 1.0e-12f
                    ? world.normal(new Matrix3f())
                    : new Matrix3f();
            // A negative determinant mirrors the node: it flips which way the bitangent points AND
            // reverses the triangle winding (glTF 3.7.2.1). Skipping the winding leaves a mirrored
            // instance back-facing, i.e. culled away entirely — looks like a failed load, not a bug.
            boolean mirrored = determinant < 0f;
            var primitives = meshes.get(meshIndex).getAsJsonObject().getAsJsonArray("primitives");
            if (primitives == null) return;
            for (var element : primitives) {
                try {
                    readPrimitive(element.getAsJsonObject(), world, normalMatrix, mirrored, jointSlots, rigidSlot);
                } finally {
                    // every primitive takes a submesh index, even one that adds nothing, so later ones keep theirs
                    builder.endSubmesh();
                }
            }
        }

        /** ⚠️ {@code JOINTS_0} indexes the SKIN's joint list, not the nodes. Getting this wrong moves
         *  each vertex with the wrong bone. */
        @Nullable
        private int[] skinJointSlots(int skinIndex) {
            if (skinIndex < 0 || jointSlotOfNode == null) return null;
            var skins = array("skins");
            if (skinIndex >= skins.size()) return null;
            var joints = skins.get(skinIndex).getAsJsonObject().getAsJsonArray("joints");
            if (joints == null) return null;
            var slots = new int[joints.size()];
            for (int i = 0; i < slots.length; i++) {
                slots[i] = jointSlotOfNode.get(joints.get(i).getAsInt());
            }
            return slots;
        }

        private void readPrimitive(JsonObject primitive, Matrix4f world, Matrix3f normalMatrix,
                                   boolean mirrored, @Nullable int[] jointSlots, int rigidSlot) {
            int mode = primitive.has("mode") ? primitive.get("mode").getAsInt() : 4;
            if (mode != 4) {
                // 4 = TRIANGLES. Strips/fans/points/lines are legal glTF but essentially never exported
                // for meshes; skipping is better than guessing a winding.
                return;
            }
            var attributes = primitive.getAsJsonObject("attributes");
            if (attributes == null || !attributes.has("POSITION")) return;

            float[] positions = readAccessor(attributes.get("POSITION").getAsInt(), 3);
            if (positions == null) return;
            int vertexCount = positions.length / 3;
            float[] normals = attributeOf(attributes, "NORMAL", 3, vertexCount);
            float[] uvs = attributeOf(attributes, "TEXCOORD_0", 2, vertexCount);
            float[] tangents = attributeOf(attributes, "TANGENT", 4, vertexCount);
            float[] colors = colorAttributeOf(attributes, vertexCount);
            float[][] extraUvs = extraUvsOf(attributes, vertexCount);
            // small integers, which a float carries exactly, so no second decode path
            float[] jointIndices = jointSlots == null ? null
                    : attributeOf(attributes, "JOINTS_0", 4, vertexCount);
            float[] jointWeights = jointIndices == null ? null
                    : attributeOf(attributes, "WEIGHTS_0", 4, vertexCount);
            if (jointWeights == null) {
                jointIndices = null; // joints without weights move nothing
            }

            int[] indices = primitive.has("indices")
                    ? readIndices(primitive.get("indices").getAsInt())
                    : sequence(vertexCount);
            if (indices == null) return;

            float handedness = mirrored ? -1f : 1f;
            if (normals == null) {
                readUnindexed(indices, vertexCount, positions, uvs, tangents, colors, extraUvs, world, normalMatrix,
                        mirrored, handedness, jointIndices, jointWeights, jointSlots, rigidSlot);
                return;
            }

            // the file's own numbering is kept: it is what JOINTS_0/WEIGHTS_0 are addressed by
            int base = -1;
            for (int v = 0; v < vertexCount; v++) {
                int index = addVertex(v, positions, normals, uvs, world, normalMatrix);
                if (base < 0) base = index;
                if (tangents != null) {
                    addTangent(index, v, tangents, world, handedness);
                }
                if (colors != null) {
                    builder.color(index, colors[v * 4], colors[v * 4 + 1], colors[v * 4 + 2], colors[v * 4 + 3]);
                }
                if (extraUvs != null) {
                    addExtraUvs(index, v, extraUvs);
                }
                if (jointIndices != null) {
                    addSkin(index, v, jointIndices, jointWeights, jointSlots);
                } else if (rigidSlot >= 0) {
                    recordSkin(index, new int[]{rigidSlot, 0, 0, 0}, RIGID_WEIGHTS, 0);
                }
            }
            for (int i = 0; i + 2 < indices.length; i += 3) {
                int a = indices[i];
                // corners 1 and 2 swap on a mirrored node, restoring the front face
                int b = indices[i + (mirrored ? 2 : 1)];
                int c = indices[i + (mirrored ? 1 : 2)];
                if (outOfRange(a, vertexCount) || outOfRange(b, vertexCount) || outOfRange(c, vertexCount)) {
                    continue;
                }
                builder.triangle(base + a, base + b, base + c);
            }
        }

        /** No {@code NORMAL} means a per-FACE normal, which no two faces can share, so de-index. */
        private void readUnindexed(int[] indices, int vertexCount, float[] positions, float[] uvs,
                                   float[] tangents, @Nullable float[] colors, @Nullable float[][] extraUvs,
                                   Matrix4f world, Matrix3f normalMatrix,
                                   boolean mirrored, float handedness, @Nullable float[] jointIndices,
                                   @Nullable float[] jointWeights, @Nullable int[] jointSlots,
                                   int rigidSlot) {
            for (int i = 0; i + 2 < indices.length; i += 3) {
                boolean ok = true;
                for (int k = 0; k < 3; k++) {
                    int src = (mirrored && k > 0) ? 3 - k : k;
                    ok &= fillCorner(k, indices[i + src], vertexCount, positions, null, uvs, tangents,
                            world, normalMatrix, handedness);
                }
                if (!ok) continue;
                faceNormal();
                builder.triangle(corner[0], corner[1], corner[2], 1f);
                int first = builder.lastFaceStart();
                if (tangents != null) {
                    for (int k = 0; k < 3; k++) {
                        var t = cornerTangent[k];
                        builder.tangent(first + k, t[0], t[1], t[2], t[3]);
                    }
                }
                if (colors != null) {
                    for (int k = 0; k < 3; k++) {
                        int src = (mirrored && k > 0) ? 3 - k : k;
                        int v = indices[i + src];
                        builder.color(first + k, colors[v * 4], colors[v * 4 + 1], colors[v * 4 + 2], colors[v * 4 + 3]);
                    }
                }
                if (extraUvs != null) {
                    for (int k = 0; k < 3; k++) {
                        int src = (mirrored && k > 0) ? 3 - k : k;
                        addExtraUvs(first + k, indices[i + src], extraUvs);
                    }
                }
                if (jointIndices != null) {
                    for (int k = 0; k < 3; k++) {
                        int src = (mirrored && k > 0) ? 3 - k : k;
                        addSkin(first + k, indices[i + src], jointIndices, jointWeights, jointSlots);
                    }
                } else if (rigidSlot >= 0) {
                    for (int k = 0; k < 3; k++) {
                        recordSkin(first + k, new int[]{rigidSlot, 0, 0, 0}, RIGID_WEIGHTS, 0);
                    }
                }
            }
        }

        /** Transform and add one of the primitive's vertices; returns its mesh index. */
        private int addVertex(int vertex, float[] positions, float[] normals, float[] uvs,
                              Matrix4f world, Matrix3f normalMatrix) {
            world.transformPosition(scratch.set(positions[vertex * 3], positions[vertex * 3 + 1],
                    positions[vertex * 3 + 2]));
            float x = scratch.x, y = scratch.y, z = scratch.z;

            float u = uvs == null ? 0f : uvs[vertex * 2];
            float v = uvs == null ? 0f : uvs[vertex * 2 + 1];

            scratch.set(normals[vertex * 3], normals[vertex * 3 + 1], normals[vertex * 3 + 2])
                    .mul(normalMatrix);
            if (isDegenerate(scratch)) scratch.set(0f, 1f, 0f);
            else scratch.normalize();

            return builder.vertex(x, y, z, u, flipV ? 1f - v : v, scratch.x, scratch.y, scratch.z, 1f);
        }

        private void addTangent(int index, int vertex, float[] tangents, Matrix4f world, float handedness) {
            world.transformDirection(scratch.set(tangents[vertex * 4], tangents[vertex * 4 + 1],
                    tangents[vertex * 4 + 2]));
            if (isDegenerate(scratch)) scratch.set(1f, 0f, 0f);
            else scratch.normalize();
            builder.tangent(index, scratch.x, scratch.y, scratch.z,
                    (tangents[vertex * 4 + 3] < 0f ? -1f : 1f) * handedness);
        }

        /** ⚠️ Weights are renormalized: quantized exports miss the required sum of 1, and that
         *  fraction scales the vertex, which looks like a model that breathes. */
        private void addSkin(int vertex, int sourceVertex, float[] jointIndices, float[] weights,
                             int[] jointSlots) {
            int at = sourceVertex * MeshSkin.INFLUENCES;
            var slots = new int[MeshSkin.INFLUENCES];
            var normalized = new float[MeshSkin.INFLUENCES];
            float total = 0f;
            for (int i = 0; i < MeshSkin.INFLUENCES; i++) {
                int local = (int) jointIndices[at + i];
                int slot = local >= 0 && local < jointSlots.length ? jointSlots[local] : -1;
                float weight = weights[at + i];
                if (slot < 0 || !(weight > 0f) || !Float.isFinite(weight)) {
                    slots[i] = 0;
                    normalized[i] = 0f;
                    continue;
                }
                slots[i] = slot;
                normalized[i] = weight;
                total += weight;
            }
            if (total > 0f && Math.abs(total - 1f) > 1.0e-4f) {
                for (int i = 0; i < MeshSkin.INFLUENCES; i++) {
                    normalized[i] /= total;
                }
            }
            recordSkin(vertex, slots, normalized, 0);
        }

        private static boolean outOfRange(int vertex, int vertexCount) {
            return vertex < 0 || vertex >= vertexCount;
        }

        /** Decode one indexed vertex into {@link #corner}/{@link #cornerTangent}, in scene space. */
        private boolean fillCorner(int slot, int vertex, int vertexCount, float[] positions,
                                   float[] normals, float[] uvs, float[] tangents,
                                   Matrix4f world, Matrix3f normalMatrix, float handedness) {
            if (vertex < 0 || vertex >= vertexCount) return false;
            var out = corner[slot];
            world.transformPosition(scratch.set(positions[vertex * 3], positions[vertex * 3 + 1],
                    positions[vertex * 3 + 2]));
            out[0] = scratch.x;
            out[1] = scratch.y;
            out[2] = scratch.z;

            float u = uvs == null ? 0f : uvs[vertex * 2];
            float v = uvs == null ? 0f : uvs[vertex * 2 + 1];
            out[3] = u;
            out[4] = flipV ? 1f - v : v;

            if (normals != null) {
                scratch.set(normals[vertex * 3], normals[vertex * 3 + 1], normals[vertex * 3 + 2])
                        .mul(normalMatrix);
                if (isDegenerate(scratch)) scratch.set(0f, 1f, 0f);
                else scratch.normalize();
                out[5] = scratch.x;
                out[6] = scratch.y;
                out[7] = scratch.z;
            }

            if (tangents != null) {
                var t = cornerTangent[slot];
                world.transformDirection(scratch.set(tangents[vertex * 4], tangents[vertex * 4 + 1],
                        tangents[vertex * 4 + 2]));
                if (isDegenerate(scratch)) scratch.set(1f, 0f, 0f);
                else scratch.normalize();
                t[0] = scratch.x;
                t[1] = scratch.y;
                t[2] = scratch.z;
                t[3] = (tangents[vertex * 4 + 3] < 0f ? -1f : 1f) * handedness;
            }
            return true;
        }

        /**
         * True when v cannot be normalized — zero length, or non-finite. The finite test is the load-bearing
         * half: NaN fails a bare {@code > epsilon} check, so a magnitude test alone would skip normalize()
         * and let the NaN through into the vertex buffer, the weld keys and the shader.
         */
        private static boolean isDegenerate(Vector3f v) {
            float len2 = v.lengthSquared();
            return !Float.isFinite(len2) || len2 <= 1.0e-20f;
        }

        /** Newell's normal of the current triangle, for a primitive that shipped without NORMAL. */
        private void faceNormal() {
            float nx = 0, ny = 0, nz = 0;
            for (int i = 0; i < 3; i++) {
                var cur = corner[i];
                var next = corner[(i + 1) % 3];
                nx += (cur[1] - next[1]) * (cur[2] + next[2]);
                ny += (cur[2] - next[2]) * (cur[0] + next[0]);
                nz += (cur[0] - next[0]) * (cur[1] + next[1]);
            }
            float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (len < 1.0e-6f) {
                nx = 0;
                ny = 0;
                nz = 1;
                len = 1;
            }
            for (var c : corner) {
                c[5] = nx / len;
                c[6] = ny / len;
                c[7] = nz / len;
            }
        }

        private float[] attributeOf(JsonObject attributes, String name, int components, int vertexCount) {
            if (!attributes.has(name)) return null;
            float[] values = readAccessor(attributes.get(name).getAsInt(), components);
            // An attribute shorter than POSITION is a malformed file; dropping it beats reading past it.
            return values != null && values.length >= vertexCount * components ? values : null;
        }

        @Nullable
        private float[] colorAttributeOf(JsonObject attributes, int vertexCount) {
            if (!attributes.has("COLOR_0")) return null;
            int idx = attributes.get("COLOR_0").getAsInt();
            float[] rgba = readAccessor(idx, 4);
            if (rgba != null && rgba.length >= vertexCount * 4) return rgba;
            float[] rgb = readAccessor(idx, 3);
            if (rgb == null || rgb.length < vertexCount * 3) return null;
            float[] expanded = new float[vertexCount * 4];
            for (int i = 0; i < vertexCount; i++) {
                expanded[i * 4] = rgb[i * 3];
                expanded[i * 4 + 1] = rgb[i * 3 + 1];
                expanded[i * 4 + 2] = rgb[i * 3 + 2];
                expanded[i * 4 + 3] = 1f;
            }
            return expanded;
        }

        @Nullable
        private float[][] extraUvsOf(JsonObject attributes, int vertexCount) {
            float[][] result = null;
            for (int ch = 1; ch <= PhotonMesh.MAX_EXTRA_UV_CHANNELS; ch++) {
                float[] uv = attributeOf(attributes, "TEXCOORD_" + ch, 2, vertexCount);
                if (uv != null) {
                    if (result == null) result = new float[PhotonMesh.MAX_EXTRA_UV_CHANNELS][];
                    result[ch - 1] = uv;
                }
            }
            return result;
        }

        private void addExtraUvs(int index, int sourceVertex, float[][] extraUvs) {
            for (int ch = 0; ch < extraUvs.length; ch++) {
                var uv = extraUvs[ch];
                if (uv != null) {
                    float u = uv[sourceVertex * 2];
                    float v = uv[sourceVertex * 2 + 1];
                    builder.extraUv(ch + 1, index, u, flipV ? 1f - v : v);
                }
            }
        }

        private static int[] sequence(int count) {
            var out = new int[count];
            for (int i = 0; i < count; i++) out[i] = i;
            return out;
        }

        // ---- buffers / accessors -------------------------------------------------------------

        private void decodeBuffers() throws IOException {
            var declared = array("buffers");
            for (int i = 0; i < declared.size(); i++) {
                var buffer = declared.get(i).getAsJsonObject();
                if (!buffer.has("uri")) {
                    // No uri = the GLB binary chunk, which by spec can only be buffer 0.
                    if (i == 0 && glbBin != null) {
                        buffers.add(glbBin);
                        continue;
                    }
                    throw new IOException("buffer " + i + " has no uri and there is no glb binary chunk");
                }
                String uri = buffer.get("uri").getAsString();
                if (!uri.startsWith("data:")) {
                    throw new IOException("buffer " + i + " points at the external file '" + uri
                            + "'. Photon reads self-contained models — re-export as .glb, or as .gltf with"
                            + " embedded buffers.");
                }
                int comma = uri.indexOf(',');
                if (comma < 0 || uri.lastIndexOf("base64", comma) < 0) {
                    throw new IOException("buffer " + i + " uses a non-base64 data uri");
                }
                buffers.add(Base64.getDecoder().decode(uri.substring(comma + 1)));
            }
        }

        /** An accessor's values as floats, {@code components} per element, or null if unreadable. */
        private float[] readAccessor(int index, int components) {
            var accessors = array("accessors");
            if (index < 0 || index >= accessors.size()) return null;
            var accessor = accessors.get(index).getAsJsonObject();
            if (accessor.has("sparse")) return null; // rare, and silently wrong if ignored
            int count = accessor.get("count").getAsInt();
            int componentType = accessor.get("componentType").getAsInt();
            int declared = componentsOf(accessor.get("type").getAsString());
            if (declared != components || count <= 0) return null;
            boolean normalized = accessor.has("normalized") && accessor.get("normalized").getAsBoolean();
            int componentSize = componentSize(componentType);
            if (componentSize == 0) return null;

            var view = bufferView(accessor);
            if (view == null) {
                return new float[count * components]; // no bufferView = all zeroes, per spec
            }
            int stride = view.stride() > 0 ? view.stride() : components * componentSize;
            int base = view.offset() + (accessor.has("byteOffset") ? accessor.get("byteOffset").getAsInt() : 0);
            var data = view.data();
            var out = new float[count * components];
            for (int i = 0; i < count; i++) {
                int element = base + i * stride;
                for (int c = 0; c < components; c++) {
                    int at = element + c * componentSize;
                    if (at + componentSize > data.limit()) return null;
                    out[i * components + c] = readComponent(data, at, componentType, normalized);
                }
            }
            return out;
        }

        private int[] readIndices(int index) {
            var accessors = array("accessors");
            if (index < 0 || index >= accessors.size()) return null;
            var accessor = accessors.get(index).getAsJsonObject();
            if (accessor.has("sparse")) return null;
            int count = accessor.get("count").getAsInt();
            int componentType = accessor.get("componentType").getAsInt();
            int componentSize = componentSize(componentType);
            if (componentSize == 0 || count <= 0) return null;
            var view = bufferView(accessor);
            if (view == null) return null;
            int stride = view.stride() > 0 ? view.stride() : componentSize;
            int base = view.offset() + (accessor.has("byteOffset") ? accessor.get("byteOffset").getAsInt() : 0);
            var data = view.data();
            var out = new int[count];
            for (int i = 0; i < count; i++) {
                int at = base + i * stride;
                if (at + componentSize > data.limit()) return null;
                out[i] = switch (componentType) {
                    case 5121 -> data.get(at) & 0xFF;
                    case 5123 -> data.getShort(at) & 0xFFFF;
                    case 5125 -> data.getInt(at);
                    default -> -1;
                };
            }
            return out;
        }

        private record View(ByteBuffer data, int offset, int stride) {
        }

        private View bufferView(JsonObject accessor) {
            if (!accessor.has("bufferView")) return null;
            var views = array("bufferViews");
            int index = accessor.get("bufferView").getAsInt();
            if (index < 0 || index >= views.size()) return null;
            var view = views.get(index).getAsJsonObject();
            int bufferIndex = view.get("buffer").getAsInt();
            if (bufferIndex < 0 || bufferIndex >= buffers.size()) return null;
            var data = ByteBuffer.wrap(buffers.get(bufferIndex)).order(ByteOrder.LITTLE_ENDIAN);
            int offset = view.has("byteOffset") ? view.get("byteOffset").getAsInt() : 0;
            int stride = view.has("byteStride") ? view.get("byteStride").getAsInt() : 0;
            return new View(data, offset, stride);
        }

        private static float readComponent(ByteBuffer data, int at, int componentType, boolean normalized) {
            return switch (componentType) {
                case 5120 -> normalized ? Math.max(data.get(at) / 127f, -1f) : data.get(at);
                case 5121 -> normalized ? (data.get(at) & 0xFF) / 255f : (data.get(at) & 0xFF);
                case 5122 -> normalized ? Math.max(data.getShort(at) / 32767f, -1f) : data.getShort(at);
                case 5123 -> normalized ? (data.getShort(at) & 0xFFFF) / 65535f : (data.getShort(at) & 0xFFFF);
                case 5125 -> data.getInt(at);
                case 5126 -> data.getFloat(at);
                default -> 0f;
            };
        }

        private static int componentSize(int componentType) {
            return switch (componentType) {
                case 5120, 5121 -> 1;
                case 5122, 5123 -> 2;
                case 5125, 5126 -> 4;
                default -> 0;
            };
        }

        private static int componentsOf(String type) {
            return switch (type) {
                case "SCALAR" -> 1;
                case "VEC2" -> 2;
                case "VEC3" -> 3;
                case "VEC4" -> 4;
                // ⚠️ inverse bind matrices arrive as MAT4; without this every skin silently fell back
                // to an identity bind pose
                case "MAT4" -> 16;
                default -> -1;
            };
        }

        private JsonArray array(String name) {
            JsonElement element = root.get(name);
            return element != null && element.isJsonArray() ? element.getAsJsonArray() : new JsonArray();
        }
    }
}
