/* Stockfish NNUE eval — C ABI for Rust (same symbols as sf_nnue_bridge). */
#pragma once

#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

/* Load big net at evalfile_path; small net from same directory. Returns 0 on success. */
int sf_nnue_init(const char* evalfile_path);

/* Centipawns from White's perspective. Requires sf_nnue_init. */
int sf_nnue_eval_cp_fen(const char* fen);

/* Legacy bitboard path (12 uint64, stm 0=white). */
int sf_nnue_eval_cp(const uint64_t bb12[12], int side_to_move);

void sf_nnue_close(void);

#ifdef __cplusplus
}
#endif
