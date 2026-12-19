def log = new File(basedir, 'build.log').text
assert log.contains('<name> can not be blank.') : 'pomchecker did not reject the POM without a name'
assert log.contains('check-maven-central (release-pom) on project gate-it-release-pom-metadata') : 'The release-pom execution did not fail the build'
