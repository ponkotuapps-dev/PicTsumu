//! Internal bounds for a single renderer operation.
//!
//! These caps reject excessive requests; they are not a guarantee of available
//! disk space or a complete process memory budget.
pub const MAX_SOURCE_INTERMEDIATE_BYTES: u64 = 1 << 40; // 1 TiB
pub const MAX_ROW_BYTES: u64 = 64 << 20; // 64 MiB
