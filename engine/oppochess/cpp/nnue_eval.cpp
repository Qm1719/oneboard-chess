// nnue_eval.cpp — Stockfish NNUE eval for Rust (static lib). See sf_nnue_bridge.cpp (same logic).

#include <array>
#include <atomic>
#include <cstdint>
#include <cstring>
#include <mutex>
#include <stdexcept>
#include <string>
#include <string_view>

#include "bitboard.h"
#include "evaluate.h"
#include "misc.h"
#include "nnue/network.h"
#include "nnue/nnue_accumulator.h"
#include "position.h"
#include "types.h"
#include "uci.h"

#include "nnue_eval.h"

using namespace Stockfish;

namespace {

std::once_flag g_init_once;
std::mutex     g_mutex;
bool           g_ready = false;

Eval::NNUE::Networks*           g_networks = nullptr;
Eval::NNUE::AccumulatorCaches*  g_caches   = nullptr;
// One accumulator stack on the heap instead of a thread_local: it is 2.5 MB, and a static
// thread_local takes that from every thread's stack when linked statically (T26). Every
// evaluation holds g_mutex, so one stack is enough.
Eval::NNUE::AccumulatorStack*   g_accum    = nullptr;

void init_stockfish_tables() {
    Bitboards::init();
    Position::init();
}

std::string fen_from_bitboards(const std::uint64_t bb12[12], int stm) {
    char board[64];
    std::memset(board, '.', sizeof(board));

    auto put = [&](int piece, char ch) {
        std::uint64_t b = bb12[piece];
        while (b) {
            int sq = pop_lsb(b);
            board[sq] = ch;
        }
    };

    put(0, 'P');
    put(1, 'N');
    put(2, 'B');
    put(3, 'R');
    put(4, 'Q');
    put(5, 'K');
    put(6, 'p');
    put(7, 'n');
    put(8, 'b');
    put(9, 'r');
    put(10, 'q');
    put(11, 'k');

    std::string fen;
    fen.reserve(128);
    for (int r = 7; r >= 0; --r) {
        int empty = 0;
        for (int f = 0; f < 8; ++f) {
            int sq = r * 8 + f;
            char c = board[sq];
            if (c == '.') {
                empty++;
            } else {
                if (empty) {
                    fen.push_back(char('0' + empty));
                    empty = 0;
                }
                fen.push_back(c);
            }
        }
        if (empty)
            fen.push_back(char('0' + empty));
        if (r)
            fen.push_back('/');
    }

    fen.push_back(' ');
    fen.push_back(stm == 0 ? 'w' : 'b');
    fen += " - - 0 1";
    return fen;
}

int eval_white_cp_from_position(Position& pos) {
    if (pos.checkers()) {
        Value se = Value(Eval::simple_eval(pos));
        Value w  = pos.side_to_move() == WHITE ? se : -se;
        return UCIEngine::to_cp(w, pos);
    }

    g_accum->reset();
    Value v = Eval::evaluate(*g_networks, pos, *g_accum, *g_caches, 0);
    Value w = pos.side_to_move() == WHITE ? v : -v;
    return UCIEngine::to_cp(w, pos);
}

}  // namespace

extern "C" {

int sf_nnue_init(const char* evalfile_path) {
    std::call_once(g_init_once, init_stockfish_tables);

    std::lock_guard<std::mutex> lock(g_mutex);

    if (g_ready)
        return 0;

    try {
        std::string path = evalfile_path ? std::string(evalfile_path) : std::string();

        g_networks =
          new Eval::NNUE::Networks(Eval::NNUE::EvalFile{EvalFileDefaultNameBig, "None", ""},
                                   Eval::NNUE::EvalFile{EvalFileDefaultNameSmall, "None", ""});

        std::string rootDir;
        std::string fileName = path;
        const auto  p1       = path.find_last_of("/\\");
        if (p1 != std::string::npos) {
            rootDir  = path.substr(0, p1 + 1);
            fileName = path.substr(p1 + 1);
        }

        const std::string smallName = std::string(EvalFileDefaultNameSmall);
        g_networks->big.load(rootDir, fileName);
        g_networks->small.load(rootDir, smallName);

        // A missing or truncated file leaves the network "initialized" with a non-zero hash, so
        // the hash alone does not prove a load (T26). verify() is the public check; it calls
        // exit() on failure, so the callback throws first and the catch below reports it.
        const auto fail_on_error = [](std::string_view msg) {
            if (msg.rfind("ERROR", 0) == 0)
                throw std::runtime_error("nnue network not loaded");
        };
        g_networks->big.verify(fileName, fail_on_error);
        g_networks->small.verify(smallName, fail_on_error);

        if (g_networks->big.get_content_hash() == 0 || g_networks->small.get_content_hash() == 0) {
            delete g_networks;
            g_networks = nullptr;
            g_ready = false;
            return 1;
        }

        g_caches = new Eval::NNUE::AccumulatorCaches(*g_networks);
        g_accum  = new Eval::NNUE::AccumulatorStack();

        g_ready = true;
        return 0;
    } catch (...) {
        g_ready = false;
        if (g_networks) {
            delete g_networks;
            g_networks = nullptr;
        }
        return 1;
    }
}

int sf_nnue_eval_cp(const std::uint64_t bb12[12], int side_to_move) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (!g_ready || !g_networks || !g_caches || !g_accum)
        return 0;

    StateInfo st;
    Position  pos;
    const std::string fen = fen_from_bitboards(bb12, side_to_move);
    pos.set(fen, false, &st);

    return eval_white_cp_from_position(pos);
}

int sf_nnue_eval_cp_fen(const char* fen_cstr) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (!g_ready || !g_networks || !g_caches || !g_accum || !fen_cstr)
        return 0;

    StateInfo st;
    Position  pos;
    pos.set(std::string(fen_cstr), false, &st);

    return eval_white_cp_from_position(pos);
}

void sf_nnue_close() {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (g_accum) {
        delete g_accum;
        g_accum = nullptr;
    }
    if (g_caches) {
        delete g_caches;
        g_caches = nullptr;
    }
    if (g_networks) {
        delete g_networks;
        g_networks = nullptr;
    }
    g_ready = false;
}

}  // extern "C"
