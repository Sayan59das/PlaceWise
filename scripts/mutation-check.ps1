# Mutation check: breaks the production code ON PURPOSE, one small change at a time, and requires
# the named tests to FAIL. A mutation that the tests do not notice ("SURVIVED") is a hole in the tests.
#
#   powershell -ExecutionPolicy Bypass -File scripts\mutation-check.ps1
#
# Never run another build while this runs: it edits files under src/ (and always restores them).

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root
$utf8 = New-Object System.Text.UTF8Encoding($false)

# Each entry: Name, File (relative), Old text, New text, All (replace every occurrence), Tests (-Dtest value)
$mutations = @(
  @{ Name='queue: put() waits with if instead of while'; File='src/main/java/com/placewise/BoundedQueue.java';
     Old='while (items.size() == capacity && !closed) {'; New='if (items.size() == capacity && !closed) {'; All=$false; Tests='BoundedQueueTest' },
  @{ Name='queue: take() waits with if instead of while'; File='src/main/java/com/placewise/BoundedQueue.java';
     Old='while (items.isEmpty() && !closed) {'; New='if (items.isEmpty() && !closed) {'; All=$false; Tests='BoundedQueueTest' },
  @{ Name='queue: take() forgets notifyAll'; File='src/main/java/com/placewise/BoundedQueue.java';
     Old='notifyAll(); // wake producers waiting for space'; New='// notifyAll removed'; All=$false; Tests='BoundedQueueTest' },
  @{ Name='board: company lock removed everywhere'; File='src/main/java/com/placewise/CompanyBoard.java';
     Old='synchronized (lock) {'; New='synchronized (new Object()) {'; All=$true; Tests='CompanyBoardTest,PlacementDriveTest' },
  @{ Name='board: newcomer displaces when it should not'; File='src/main/java/com/placewise/CompanyBoard.java';
     Old='BEST_FIRST.compare(application, worst) < 0'; New='BEST_FIRST.compare(application, worst) > 0'; All=$false; Tests='CompanyBoardTest,PlacementDriveTest' },
  @{ Name='board: withdrawal promotes nobody'; File='src/main/java/com/placewise/CompanyBoard.java';
     Old='Application next = waitlist.poll();'; New='Application next = null;'; All=$false; Tests='CompanyBoardTest,PlacementDriveTest' },
  @{ Name='recruiter: skips the eligibility check'; File='src/main/java/com/placewise/Recruiter.java';
     Old='if (!result.eligible) {'; New='if (false) {'; All=$false; Tests='PlacementDriveTest' },
  @{ Name='ranking: backlog tie-break removed'; File='src/main/java/com/placewise/Student.java';
     Old='int byBacklogs = Integer.compare(this.activeBacklogs, other.activeBacklogs);'; New='int byBacklogs = 0;'; All=$false; Tests='EligibilityTest,ModelTest' },
  @{ Name='cgpa rule: boundary becomes exclusive'; File='src/main/java/com/placewise/CgpaRule.java';
     Old='compareTo(company.getMinCgpa()) >= 0'; New='compareTo(company.getMinCgpa()) > 0'; All=$false; Tests='EligibilityTest' },
  @{ Name='backlog rule: boundary becomes exclusive'; File='src/main/java/com/placewise/BacklogRule.java';
     Old='backlogs <= company.getMaxBacklogs()'; New='backlogs < company.getMaxBacklogs()'; All=$false; Tests='EligibilityTest' },
  @{ Name='checker: reports only the first failure'; File='src/main/java/com/placewise/EligibilityChecker.java';
     Old='failedReasons.add(reason);'; New='if (failedReasons.isEmpty()) { failedReasons.add(reason); }'; All=$false; Tests='EligibilityTest,InsightsTest' },
  @{ Name='validation: CGPA 10.01 accepted'; File='src/main/java/com/placewise/Student.java';
     Old='if (!isBetween(cgpa, MIN_CGPA, MAX_CGPA)) {'; New='if (!isBetween(cgpa, MIN_CGPA, new BigDecimal("10.01"))) {'; All=$false; Tests='ModelTest' },
  @{ Name='what-if: CGPA no longer capped at 10'; File='src/main/java/com/placewise/Insights.java';
     Old='student.getCgpa().add(cgpaIncrease).min(Student.MAX_CGPA)'; New='student.getCgpa().add(cgpaIncrease)'; All=$false; Tests='InsightsTest' },
  @{ Name='audit log: log() not synchronized'; File='src/main/java/com/placewise/AuditLog.java';
     Old='public synchronized void log('; New='public void log('; All=$false; Tests='AuditLogTest' },
  @{ Name='safe allocator: lock removed'; File='src/main/java/com/placewise/SafeSeatAllocator.java';
     Old='synchronized (locks[companyIndex]) {'; New='synchronized (new Object()) {'; All=$true; Tests='RaceDemoTest' },
  @{ Name='jdbc: transaction never switches auto-commit off'; File='src/main/java/com/placewise/DatabaseStorage.java';
     Old='connection.setAutoCommit(false);           // start the transaction'; New='// auto-commit left on'; All=$false; Tests='StorageTest*' },
  @{ Name='jdbc: duplicate keys not recognised'; File='src/main/java/com/placewise/DatabaseStorage.java';
     Old='boolean h2 = "23505".equals(e.getSQLState());'; New='boolean h2 = false;'; All=$false; Tests='StorageTest*' },
  @{ Name='import: rows already stored are not refused'; File='src/main/java/com/placewise/PlacementManager.java';
     Old='if (existing.contains(roll)) {'; New='if (false) {'; All=$false; Tests='ManagerTest' },
  @{ Name='invariants: seat-overflow check disabled'; File='src/main/java/com/placewise/DriveInvariants.java';
     Old='if (selected.size() > seats) {'; New='if (false) {'; All=$false; Tests='DriveInvariantsTest' },
  @{ Name='csv: doubled quotes no longer unescaped'; File='src/main/java/com/placewise/CsvFile.java';
     Old='} else if (i + 1 < line.length() && line.charAt(i + 1) == ''"'') {'; New='} else if (false) {'; All=$false; Tests='CsvFileTest' }
)

# Run through cmd.exe so that Windows PowerShell 5.1 never sees the test JVM's stderr (a mutated class
# prints stack traces there, and PowerShell would turn them into terminating errors).
function Run-Build([string]$buildArgs) {
  cmd /c ".\build.bat $buildArgs > nul 2>&1"
  return $LASTEXITCODE
}

$results = @()
foreach ($m in $mutations) {
  $path = Join-Path $root $m.File
  $original = [IO.File]::ReadAllText($path)
  $count = ([regex]::Matches($original, [regex]::Escape($m.Old))).Count
  if ($count -eq 0 -or (-not $m.All -and $count -ne 1)) {
    $results += [pscustomobject]@{ Mutation=$m.Name; Verdict="BAD PATTERN ($count matches)" }
    continue
  }
  try {
    [IO.File]::WriteAllText($path, $original.Replace($m.Old, $m.New), $utf8)
    if ((Run-Build '') -ne 0) {
      $verdict = 'INVALID (does not compile)'
    } else {
      $exit = Run-Build "test $($m.Tests)"
      $verdict = if ($exit -ne 0) { 'KILLED' } else { 'SURVIVED' }
    }
  } finally {
    [IO.File]::WriteAllText($path, $original, $utf8)
  }
  Write-Host ("{0,-10} {1}" -f $verdict, $m.Name)
  $results += [pscustomobject]@{ Mutation=$m.Name; Verdict=$verdict }
}

Run-Build '' | Out-Null   # leave target/ consistent with the restored sources
$killed = ($results | Where-Object Verdict -eq 'KILLED').Count
Write-Host ""
Write-Host "Killed $killed of $($results.Count) mutations."
$results | Format-Table -AutoSize | Out-String | Write-Host
if ($killed -ne $results.Count) { exit 1 }
