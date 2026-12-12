def log = new File(basedir, 'build.log').text
for (rule in ['RequireProfileIdsExist', 'RequireNoRepositories', 'BanDynamicVersions', 'BannedDependencies']) {
    assert log.contains("${rule} failed") : "enforcer rule ${rule} did not fail"
}
