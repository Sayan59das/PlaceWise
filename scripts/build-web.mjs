// Build React before Java packaging. Install only when the lockfile changed or
// dependencies are missing. Node is used at build time, never by the Java app.
import { createHash } from 'node:crypto';
import { existsSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { spawnSync } from 'node:child_process';

const root = dirname(dirname(fileURLToPath(import.meta.url)));
const frontend = join(root, 'frontend');
const lockPath = join(frontend, 'package-lock.json');
const stampPath = join(frontend, 'node_modules', '.placewise-lock');
const lockText = readFileSync(lockPath, 'utf8');
const manifestText = readFileSync(join(frontend, 'package.json'), 'utf8');
const fingerprint = createHash('sha256').update(lockText).update(manifestText).digest('hex');

function npm(args) {
  const result = process.platform === 'win32'
    ? spawnSync(process.env.ComSpec || 'cmd.exe', ['/d', '/s', '/c', 'npm.cmd ' + args.join(' ')], { cwd: frontend, stdio: 'inherit' })
    : spawnSync('npm', args, { cwd: frontend, stdio: 'inherit' });
  if (result.error) throw result.error;
  if (result.status !== 0) process.exit(result.status || 1);
}
function installedDependenciesMatch() {
  try {
    const wanted = JSON.parse(lockText).packages;
    const installed = JSON.parse(readFileSync(join(frontend, 'node_modules', '.package-lock.json'), 'utf8')).packages;
    return Object.entries(wanted).every(([name, dependency]) => !name || dependency.optional || installed[name]?.version === dependency.version);
  } catch { return false; }
}
const matches = existsSync(stampPath) ? readFileSync(stampPath, 'utf8') === fingerprint : installedDependenciesMatch();
if (!matches || !existsSync(join(frontend, 'node_modules', 'vite'))) npm(['ci', '--no-fund', '--no-audit']);
writeFileSync(stampPath, fingerprint);
npm(['run', 'build']);
