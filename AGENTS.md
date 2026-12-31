# Unofficial Quality Captains fork

Never create or submit a pull request to the upstream Quality Captains repository. This includes draft and automated pull requests.

- Use `upstream/main` only to fetch and compare Dal's source.
- Work directly on the single `master` branch of `mordzerat/QualityCaptains`. Push commits, tags and releases only to this fork.
- Label documentation and releases as unofficial. Preserve Dal's credits, contributor acknowledgements, source and license.

## Release checks

- Keep source in `src/`, tests in `tests/` and the runtime JAR in `jars/`. Keep local dependencies and IDE files out of Git.
- Run `python tools/build.py` with the Starsector directory as its argument. Use Mikohime's JDK targeting Java 17. Test with and without xCORE.
- Keep xCORE optional. Send immutable snapshots to workers. Keep Starsector APIs, UI, Intel, skill and stat updates on the game thread.
- Keep the mod ID `QualityCaptains`, `jars/Captains.jar`, the three optional tier folders and the version checker paths stable.
- Match the version in `mod_info.json`, `qc.version`, the README and changelog. Run `python tools/verify.py` and `python tools/package.py`.
- Publish `Quality.Captains.zip` and `SHA256SUMS.txt` under a `vMAJOR.MINOR.PATCH` tag.
