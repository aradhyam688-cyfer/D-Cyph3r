package com.pocketai.app

import kotlin.math.abs

object ChessTracker {
    const val START_FEN = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"

    private data class Move(
        val fromR: Int,
        val fromC: Int,
        val toR: Int,
        val toC: Int,
        val piece: Char,
        val capture: Boolean,
        val promo: Char? = null,
        val isCastleKing: Boolean = false,
        val isCastleQueen: Boolean = false,
        val isEnPassant: Boolean = false
    )

    private class BoardState(
        val board: Array<CharArray>, // row 0 = rank 8, row 7 = rank 1; col 0 = file a
        var whiteTurn: Boolean,
        var castling: String,
        var epR: Int,
        var epC: Int,
        var halfMove: Int,
        var fullMove: Int
    ) {
        fun copy(): BoardState = BoardState(
            Array(8) { board[it].copyOf() },
            whiteTurn, castling, epR, epC, halfMove, fullMove
        )

        fun toFen(): String {
            val sb = StringBuilder()
            for (r in 0 until 8) {
                var empty = 0
                for (c in 0 until 8) {
                    val ch = board[r][c]
                    if (ch == '.') empty++ else {
                        if (empty > 0) { sb.append(empty); empty = 0 }
                        sb.append(ch)
                    }
                }
                if (empty > 0) sb.append(empty)
                if (r < 7) sb.append('/')
            }
            sb.append(' ').append(if (whiteTurn) 'w' else 'b')
            sb.append(' ').append(castling.ifEmpty { "-" })
            sb.append(' ').append(if (epR in 0..7 && epC in 0..7) sqName(epR, epC) else "-")
            sb.append(' ').append(halfMove).append(' ').append(fullMove)
            return sb.toString()
        }
    }

    private fun sqName(r: Int, c: Int): String = "${'a' + c}${8 - r}"
    private fun isWhitePiece(ch: Char): Boolean = ch in 'A'..'Z'
    private fun isOwn(ch: Char, white: Boolean): Boolean = ch != '.' && (isWhitePiece(ch) == white)
    private fun isEnemy(ch: Char, white: Boolean): Boolean = ch != '.' && (isWhitePiece(ch) != white)

    private fun parseFen(fen: String): BoardState {
        val parts = fen.trim().split(Regex("\\s+"))
        val rows = parts[0].split('/')
        val b = Array(8) { CharArray(8) { '.' } }
        for (r in 0 until minOf(8, rows.size)) {
            var c = 0
            for (ch in rows[r]) {
                if (ch.isDigit()) c += ch - '0'
                else if (c < 8) b[r][c++] = ch
            }
        }
        val wt = parts.getOrNull(1) != "b"
        val cast = parts.getOrNull(2)?.takeIf { it != "-" } ?: ""
        val ep = parts.getOrNull(3)
        var epR = -1; var epC = -1
        if (ep != null && ep.length == 2 && ep[0] in 'a'..'h' && ep[1] in '1'..'8') {
            epC = ep[0] - 'a'
            epR = 8 - (ep[1] - '0')
        }
        val hm = parts.getOrNull(4)?.toIntOrNull() ?: 0
        val fm = parts.getOrNull(5)?.toIntOrNull() ?: 1
        return BoardState(b, wt, cast, epR, epC, hm, fm)
    }

    private fun isAttacked(s: BoardState, tr: Int, tc: Int, byWhite: Boolean): Boolean {
        val b = s.board
        // Pawns
        val pRow = if (byWhite) tr + 1 else tr - 1
        val pawnCh = if (byWhite) 'P' else 'p'
        if (pRow in 0..7) {
            if (tc - 1 >= 0 && b[pRow][tc - 1] == pawnCh) return true
            if (tc + 1 <= 7 && b[pRow][tc + 1] == pawnCh) return true
        }
        // Knights
        val nCh = if (byWhite) 'N' else 'n'
        val kOff = arrayOf(-2 to -1, -2 to 1, -1 to -2, -1 to 2, 1 to -2, 1 to 2, 2 to -1, 2 to 1)
        for ((dr, dc) in kOff) {
            val nr = tr + dr; val nc = tc + dc
            if (nr in 0..7 && nc in 0..7 && b[nr][nc] == nCh) return true
        }
        // Bishops / Queens
        val bCh = if (byWhite) 'B' else 'b'
        val qCh = if (byWhite) 'Q' else 'q'
        val diag = arrayOf(-1 to -1, -1 to 1, 1 to -1, 1 to 1)
        for ((dr, dc) in diag) {
            var nr = tr + dr; var nc = tc + dc
            while (nr in 0..7 && nc in 0..7) {
                val ch = b[nr][nc]
                if (ch != '.') {
                    if (ch == bCh || ch == qCh) return true
                    break
                }
                nr += dr; nc += dc
            }
        }
        // Rooks / Queens
        val rCh = if (byWhite) 'R' else 'r'
        val ortho = arrayOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1)
        for ((dr, dc) in ortho) {
            var nr = tr + dr; var nc = tc + dc
            while (nr in 0..7 && nc in 0..7) {
                val ch = b[nr][nc]
                if (ch != '.') {
                    if (ch == rCh || ch == qCh) return true
                    break
                }
                nr += dr; nc += dc
            }
        }
        // King
        val kingCh = if (byWhite) 'K' else 'k'
        for (dr in -1..1) for (dc in -1..1) {
            if (dr == 0 && dc == 0) continue
            val nr = tr + dr; val nc = tc + dc
            if (nr in 0..7 && nc in 0..7 && b[nr][nc] == kingCh) return true
        }
        return false
    }

    private fun isInCheck(s: BoardState, white: Boolean): Boolean {
        val target = if (white) 'K' else 'k'
        for (r in 0 until 8) for (c in 0 until 8) {
            if (s.board[r][c] == target) return isAttacked(s, r, c, !white)
        }
        return false
    }

    private fun applyMove(s: BoardState, m: Move): BoardState {
        val ns = s.copy()
        val b = ns.board
        val moved = b[m.fromR][m.fromC]
        val white = isWhitePiece(moved)
        b[m.fromR][m.fromC] = '.'
        if (m.isEnPassant) {
            b[m.fromR][m.toC] = '.'
        }
        b[m.toR][m.toC] = m.promo?.let { if (white) it.uppercaseChar() else it.lowercaseChar() } ?: moved
        if (m.isCastleKing) {
            val row = if (white) 7 else 0
            b[row][5] = b[row][7]; b[row][7] = '.'
        } else if (m.isCastleQueen) {
            val row = if (white) 7 else 0
            b[row][3] = b[row][0]; b[row][0] = '.'
        }
        // Castling rights
        var cr = ns.castling
        if (moved == 'K') cr = cr.replace("K", "").replace("Q", "")
        if (moved == 'k') cr = cr.replace("k", "").replace("q", "")
        if (m.fromR == 7 && m.fromC == 7 || m.toR == 7 && m.toC == 7) cr = cr.replace("K", "")
        if (m.fromR == 7 && m.fromC == 0 || m.toR == 7 && m.toC == 0) cr = cr.replace("Q", "")
        if (m.fromR == 0 && m.fromC == 7 || m.toR == 0 && m.toC == 7) cr = cr.replace("k", "")
        if (m.fromR == 0 && m.fromC == 0 || m.toR == 0 && m.toC == 0) cr = cr.replace("q", "")
        ns.castling = cr
        // En passant
        if (moved.uppercaseChar() == 'P' && abs(m.toR - m.fromR) == 2) {
            ns.epR = (m.fromR + m.toR) / 2
            ns.epC = m.fromC
        } else {
            ns.epR = -1; ns.epC = -1
        }
        ns.halfMove = if (moved.uppercaseChar() == 'P' || m.capture) 0 else ns.halfMove + 1
        if (!ns.whiteTurn) ns.fullMove++
        ns.whiteTurn = !ns.whiteTurn
        return ns
    }

    private fun generatePseudoMoves(s: BoardState): List<Move> {
        val out = mutableListOf<Move>()
        val w = s.whiteTurn
        val b = s.board
        for (r in 0 until 8) for (c in 0 until 8) {
            val ch = b[r][c]
            if (!isOwn(ch, w)) continue
            when (ch.uppercaseChar()) {
                'P' -> {
                    val dir = if (w) -1 else 1
                    val startR = if (w) 6 else 1
                    val promoR = if (w) 0 else 7
                    val nr = r + dir
                    if (nr in 0..7 && b[nr][c] == '.') {
                        if (nr == promoR) {
                            for (pr in charArrayOf('Q', 'R', 'B', 'N'))
                                out.add(Move(r, c, nr, c, 'P', false, pr))
                        } else {
                            out.add(Move(r, c, nr, c, 'P', false))
                            val nr2 = r + 2 * dir
                            if (r == startR && b[nr2][c] == '.')
                                out.add(Move(r, c, nr2, c, 'P', false))
                        }
                    }
                    for (dc in intArrayOf(-1, 1)) {
                        val nc = c + dc
                        if (nr in 0..7 && nc in 0..7) {
                            if (isEnemy(b[nr][nc], w)) {
                                if (nr == promoR) {
                                    for (pr in charArrayOf('Q', 'R', 'B', 'N'))
                                        out.add(Move(r, c, nr, nc, 'P', true, pr))
                                } else out.add(Move(r, c, nr, nc, 'P', true))
                            } else if (nr == s.epR && nc == s.epC) {
                                out.add(Move(r, c, nr, nc, 'P', true, isEnPassant = true))
                            }
                        }
                    }
                }
                'N' -> {
                    val off = arrayOf(-2 to -1, -2 to 1, -1 to -2, -1 to 2, 1 to -2, 1 to 2, 2 to -1, 2 to 1)
                    for ((dr, dc) in off) {
                        val nr = r + dr; val nc = c + dc
                        if (nr in 0..7 && nc in 0..7 && !isOwn(b[nr][nc], w))
                            out.add(Move(r, c, nr, nc, 'N', isEnemy(b[nr][nc], w)))
                    }
                }
                'B', 'R', 'Q' -> {
                    val dirs = when (ch.uppercaseChar()) {
                        'B' -> arrayOf(-1 to -1, -1 to 1, 1 to -1, 1 to 1)
                        'R' -> arrayOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1)
                        else -> arrayOf(-1 to -1, -1 to 1, 1 to -1, 1 to 1, -1 to 0, 1 to 0, 0 to -1, 0 to 1)
                    }
                    for ((dr, dc) in dirs) {
                        var nr = r + dr; var nc = c + dc
                        while (nr in 0..7 && nc in 0..7) {
                            val t = b[nr][nc]
                            if (t == '.') out.add(Move(r, c, nr, nc, ch.uppercaseChar(), false))
                            else {
                                if (isEnemy(t, w)) out.add(Move(r, c, nr, nc, ch.uppercaseChar(), true))
                                break
                            }
                            nr += dr; nc += dc
                        }
                    }
                }
                'K' -> {
                    for (dr in -1..1) for (dc in -1..1) {
                        if (dr == 0 && dc == 0) continue
                        val nr = r + dr; val nc = c + dc
                        if (nr in 0..7 && nc in 0..7 && !isOwn(b[nr][nc], w))
                            out.add(Move(r, c, nr, nc, 'K', isEnemy(b[nr][nc], w)))
                    }
                    val row = if (w) 7 else 0
                    val kFlag = if (w) 'K' else 'k'
                    val qFlag = if (w) 'Q' else 'q'
                    if (r == row && c == 4 && !isInCheck(s, w)) {
                        if (kFlag in s.castling && b[row][5] == '.' && b[row][6] == '.' &&
                            !isAttacked(s, row, 5, !w) && !isAttacked(s, row, 6, !w)) {
                            out.add(Move(row, 4, row, 6, 'K', false, isCastleKing = true))
                        }
                        if (qFlag in s.castling && b[row][3] == '.' && b[row][2] == '.' && b[row][1] == '.' &&
                            !isAttacked(s, row, 3, !w) && !isAttacked(s, row, 2, !w)) {
                            out.add(Move(row, 4, row, 2, 'K', false, isCastleQueen = true))
                        }
                    }
                }
            }
        }
        return out
    }

    private fun generateLegalMoves(s: BoardState): List<Move> {
        val w = s.whiteTurn
        return generatePseudoMoves(s).filter { !isInCheck(applyMove(s, it), w) }
    }

    private fun toSan(m: Move, allLegal: List<Move>, after: BoardState): String {
        if (m.isCastleKing) return addCheckSuffix("O-O", after)
        if (m.isCastleQueen) return addCheckSuffix("O-O-O", after)
        val sb = StringBuilder()
        if (m.piece == 'P') {
            if (m.capture) sb.append('a' + m.fromC).append('x')
        } else {
            sb.append(m.piece)
            val ambig = allLegal.filter {
                it.piece == m.piece && it.toR == m.toR && it.toC == m.toC &&
                    (it.fromR != m.fromR || it.fromC != m.fromC)
            }
            if (ambig.isNotEmpty()) {
                val sameFile = ambig.any { it.fromC == m.fromC }
                val sameRank = ambig.any { it.fromR == m.fromR }
                if (!sameFile) sb.append('a' + m.fromC)
                else if (!sameRank) sb.append(8 - m.fromR)
                else sb.append('a' + m.fromC).append(8 - m.fromR)
            }
            if (m.capture) sb.append('x')
        }
        sb.append(sqName(m.toR, m.toC))
        if (m.promo != null) sb.append('=').append(m.promo)
        return addCheckSuffix(sb.toString(), after)
    }

    private fun addCheckSuffix(base: String, after: BoardState): String {
        if (!isInCheck(after, after.whiteTurn)) return base
        val oppLegal = generateLegalMoves(after)
        return base + if (oppLegal.isEmpty()) "#" else "+"
    }

    private fun cleanSan(raw: String): String =
        raw.trim()
            .replace("0-0-0", "O-O-O")
            .replace("0-0", "O-O")
            .replace(Regex("[+#!?]+$"), "")

    private fun matchSan(s: BoardState, legal: List<Move>, rawSan: String): Move? {
        val target = cleanSan(rawSan)
        if (target.isEmpty()) return null
        if (target == "O-O") return legal.firstOrNull { it.isCastleKing }
        if (target == "O-O-O") return legal.firstOrNull { it.isCastleQueen }
        for (m in legal) {
            val san = cleanSan(toSan(m, legal, applyMove(s, m)))
            if (san.equals(target, ignoreCase = false)) return m
        }
        // Fallback: ignore case on disambiguation/piece if unambiguous destination
        val rx = Regex("^([NBRQK])?([a-h])?([1-8])?x?([a-h][1-8])(?:=([QRBN]))?$", RegexOption.IGNORE_CASE)
        val match = rx.find(target) ?: return null
        val p = match.groupValues[1].uppercase().firstOrNull() ?: 'P'
        val disFile = match.groupValues[2].lowercase().firstOrNull()
        val disRank = match.groupValues[3].firstOrNull()
        val dest = match.groupValues[4].lowercase()
        val promo = match.groupValues[5].uppercase().firstOrNull()
        val toC = dest[0] - 'a'
        val toR = 8 - (dest[1] - '0')
        val cands = legal.filter { m ->
            m.piece == p && m.toR == toR && m.toC == toC &&
                (disFile == null || ('a' + m.fromC) == disFile) &&
                (disRank == null || (8 - m.fromR).digitToChar() == disRank) &&
                (promo == null || m.promo == promo)
        }
        return if (cands.size == 1) cands[0] else cands.firstOrNull { it.promo == 'Q' || promo == null }
    }

    private fun replay(moves: List<String>, startFen: String = START_FEN): BoardState {
        var s = parseFen(startFen)
        for (raw in moves) {
            val legal = generateLegalMoves(s)
            val m = matchSan(s, legal, raw) ?: break
            s = applyMove(s, m)
        }
        return s
    }

    fun toFen(moves: List<String>, startFen: String = START_FEN): String =
        replay(moves, startFen).toFen()

    fun sideToMove(moves: List<String>, startFen: String = START_FEN): String =
        if (replay(moves, startFen).whiteTurn) "White" else "Black"

    fun legalMoves(moves: List<String>, startFen: String = START_FEN): List<String> {
        val s = replay(moves, startFen)
        val legal = generateLegalMoves(s)
        return legal.map { toSan(it, legal, applyMove(s, it)) }
    }

    fun isLegalMove(moves: List<String>, san: String, startFen: String = START_FEN): Boolean {
        val s = replay(moves, startFen)
        return matchSan(s, generateLegalMoves(s), san) != null
    }

    fun promptBlock(moves: List<String>, startFen: String = START_FEN, maxList: Int = 32): String {
        val s = replay(moves, startFen)
        val legal = generateLegalMoves(s)
        val sans = legal.map { toSan(it, legal, applyMove(s, it)) }
        if (sans.isEmpty()) {
            val status = if (isInCheck(s, s.whiteTurn)) "CHECKMATE" else "STALEMATE"
            return "CHESS_STATE: $status (0 legal moves)"
        }
        val shown = sans.take(maxList).joinToString(", ") +
            if (sans.size > maxList) " (+${sans.size - maxList} more)" else ""
        return "FEN: ${s.toFen()}\nSIDE_TO_MOVE: ${if (s.whiteTurn) "White" else "Black"}\nLEGAL_MOVES (${sans.size}): $shown\nCHESS_RULE: Pick EXACTLY ONE move from LEGAL_MOVES."
    }
}
