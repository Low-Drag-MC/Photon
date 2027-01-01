package com.lowdragmc.photon.client.vfx.compiler;

/**
 * How kernels find the pieces of a mesh: a header with how many there are, then {@link #WORDS} for each and at last the
 * pieces each one touches.
 *
 * <p>⚠️ MIRRORS {@code PieceTable}, which writes them.</p>
 */
public final class PieceGlsl {
    public static final int HEADER = 8;
    public static final int WORDS = 16;
    /** As many numbers as the light of an instance has room for; particles beyond are not drawn. */
    public static final int MOST = 1 << 16;
    /** Words into a piece: its middle, the first of its indices, the turn of its box, the edges of that, how many indices it has, its volume when that of the average is 1. */
    public static final int MIDDLE = 0, FIRST_INDEX = 3, TURN = 4, BOX = 8, INDEX_COUNT = 11, WEIGHT = 12, FIRST_BOND = 13, BONDS = 14, ENDS = 15;

    static final String BUFFER = """
            layout(std430, binding = 8) readonly buffer PV_Pieces {
                int pv_pieceCount;
                uint pv_piecesUnused[7];
                uint pv_pieces[];
            };
            #define PV_MARKED(light) (((light) & 0x00FF00FFu) | (pv_n & 0xFFu) << 8u | (pv_n & 0xFF00u) << 16u)
            """;

    private PieceGlsl() {
    }

    /** Each particle has a draw to itself, with the piece it shows. */
    static String draw(boolean indexed) {
        return "    int pv_piece = " + (indexed ? "p_meshIndex >= 0 ? p_meshIndex % max(pv_pieceCount, 1) : 0"
                : "int(pv_unit(pv_hash(uint(p_particleId) ^ pv_hash(uint(pv_meshSeed)))) * float(pv_pieceCount))") + ";\n" + """
                    if (pv_n < @mostu) {
                        uint pv_command = pv_n * 5u;
                        pv_drawArguments[pv_command] = p_alive && pv_pieceCount > 0 ? pv_pieces[pv_piece * @words + @count] : 0u;
                        pv_drawArguments[pv_command + 1u] = 1u;
                        pv_drawArguments[pv_command + 2u] = pv_pieceCount > 0 ? pv_pieces[pv_piece * @words + @first] : 0u;
                        pv_drawArguments[pv_command + 3u] = 0u;
                        pv_drawArguments[pv_command + 4u] = pv_n;
                    }
                """.replace("@most", "" + MOST).replace("@words", "" + WORDS).replace("@count", "" + INDEX_COUNT).replace("@first", "" + FIRST_INDEX);
    }
}
