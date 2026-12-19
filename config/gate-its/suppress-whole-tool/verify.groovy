def log = new File(basedir, 'build.log').text
assert log.contains("The warning 'PMD' cannot be suppressed at this location") : 'Checkstyle did not reject @SuppressWarnings("PMD")'
assert log.contains("The warning 'all' cannot be suppressed at this location") : 'Checkstyle did not reject @SuppressWarnings("all")'
assert log.contains('NOPMD silences every PMD rule') : 'Checkstyle did not reject a NOPMD marker'
