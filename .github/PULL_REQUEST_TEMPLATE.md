## Summary
<!-- Describe what this pull request changes and why. -->

## Type of Change
- [ ] Bug fix
- [ ] Feature / Enhancement
- [ ] Documentation
- [ ] Security / Reliability / Packaging

## Verification Checklist
- [ ] Backend tests pass (`cd apps/backend && mvn clean test`)
- [ ] Frontend tests, typecheck & build pass (`cd apps/desktop && pnpm test && pnpm typecheck && pnpm build`)
- [ ] Tauri Rust checks & tests pass (`cd apps/desktop/src-tauri && cargo check && cargo test`)
- [ ] Preserves 100% offline-first, zero-cost, privacy-focused principles
- [ ] No secrets, personal data, or local absolute paths committed
