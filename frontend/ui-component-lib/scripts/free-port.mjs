import { execFileSync } from 'node:child_process';

const port = Number(process.env.PORT || 3001);

function pidsListeningOn(portNumber) {
  try {
    const output = execFileSync(
      'lsof',
      ['-nP', `-iTCP:${portNumber}`, '-sTCP:LISTEN', '-t'],
      { encoding: 'utf8' }
    );
    return [...new Set(output.split(/\s+/).filter(Boolean))];
  } catch (error) {
    if (error.status === 1) {
      return [];
    }
    throw error;
  }
}

const pids = pidsListeningOn(port);

for (const pid of pids) {
  try {
    process.kill(Number(pid), 'SIGTERM');
    console.log(`Stopped process ${pid} on port ${port}`);
  } catch (error) {
    if (error.code !== 'ESRCH') {
      throw error;
    }
  }
}
