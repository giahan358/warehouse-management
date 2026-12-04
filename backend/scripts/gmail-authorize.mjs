// Run locally with Node 22. No dependencies, credentials in arguments, or email sending.
import { createServer } from 'node:http';
import { randomBytes, createHash, timingSafeEqual } from 'node:crypto';
import { createInterface } from 'node:readline/promises';
import { Writable } from 'node:stream';
import { stdin, stdout } from 'node:process';
import { writeFile } from 'node:fs/promises';
import { fileURLToPath, pathToFileURL } from 'node:url';
import { resolve } from 'node:path';

const SCOPE = 'https://www.googleapis.com/auth/gmail.send';
const outputPath = fileURLToPath(new URL('../.env.gmail', import.meta.url));

export function authorizationUrl(clientId, redirectUri, state, verifier) {
  const url = new URL('https://accounts.google.com/o/oauth2/v2/auth');
  url.search = new URLSearchParams({
    client_id: clientId, redirect_uri: redirectUri, response_type: 'code', scope: SCOPE,
    state, access_type: 'offline', prompt: 'consent select_account',
    code_challenge: createHash('sha256').update(verifier).digest('base64url'),
    code_challenge_method: 'S256',
  }).toString();
  return url.toString();
}

async function main() {
  if (!stdin.isTTY) throw new Error('Run this command in an interactive terminal on your own computer.');
  let hidden = false;
  const terminal = new Writable({ write(chunk, encoding, done) {
    if (!hidden) stdout.write(chunk, encoding);
    done();
  }});
  const rl = createInterface({ input: stdin, output: terminal, terminal: true });
  let clientId, clientSecret, from;
  try {
    console.log('Use the Desktop app client Kho SGU Mail. Do not use the Google Login web client.');
    clientId = (await rl.question('Gmail Client ID: ')).trim();
    stdout.write('Gmail Client Secret (hidden while typing/pasting): ');
    hidden = true;
    clientSecret = (await rl.question('')).trim();
    hidden = false;
    stdout.write('\n');
    from = (await rl.question('Gmail address that will SEND notifications: ')).trim();
  } finally { hidden = false; rl.close(); }
  if (!/^[\w-]+\.apps\.googleusercontent\.com$/.test(clientId) || !clientSecret
      || /[\r\n]/.test(clientSecret) || !/^[^\s=@]+@[^\s@]+\.[^\s@]+$/.test(from))
    throw new Error('Invalid Client ID, Client Secret or sender email.');

  const state = randomBytes(32).toString('base64url');
  const verifier = randomBytes(48).toString('base64url');
  let resolveCode, rejectCode;
  const codePromise = new Promise((resolve, reject) => { resolveCode = resolve; rejectCode = reject; });
  const server = createServer((request, response) => {
    const url = new URL(request.url, 'http://127.0.0.1');
    response.setHeader('Content-Type', 'text/plain; charset=utf-8');
    response.setHeader('Cache-Control', 'no-store');
    response.setHeader('Referrer-Policy', 'no-referrer');
    if (url.pathname !== '/oauth2/callback') { response.writeHead(404).end(); return; }
    const receivedState = Buffer.from(url.searchParams.get('state') ?? '');
    const expectedState = Buffer.from(state);
    if (receivedState.length !== expectedState.length || !timingSafeEqual(receivedState, expectedState)) {
      response.writeHead(400).end('Invalid OAuth state. Return to the original authorization link.'); return;
    }
    if (url.searchParams.has('error')) {
      response.writeHead(400).end('Authorization was not granted. Return to the terminal.');
      rejectCode(new Error('Gmail authorization was denied.')); return;
    }
    const code = url.searchParams.get('code');
    if (!code) { response.writeHead(400).end('Missing authorization code.'); return; }
    response.end('Google authorization received. Return to the terminal to finish. You may close this tab.');
    resolveCode(code);
  });
  await new Promise((resolve, reject) => {
    server.once('error', reject);
    server.listen(0, '127.0.0.1', resolve);
  });
  const redirectUri = `http://127.0.0.1:${server.address().port}/oauth2/callback`;
  const timer = setTimeout(() => rejectCode(new Error('Authorization timed out after 5 minutes. Run again.')), 300_000);
  try {
    console.log('\nOpen this Google link in your browser (Ctrl+click or copy):\n');
    console.log(authorizationUrl(clientId, redirectUri, state, verifier));
    console.log(`\nSelect ${from}, verify the app name and grant only permission to send email.`);
    const code = await codePromise;
    const response = await fetch('https://oauth2.googleapis.com/token', {
      method: 'POST', signal: AbortSignal.timeout(20_000),
      headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
      body: new URLSearchParams({ client_id: clientId, client_secret: clientSecret, code,
        code_verifier: verifier, redirect_uri: redirectUri, grant_type: 'authorization_code' }),
    });
    if (!response.ok) throw new Error(`Google token exchange failed (HTTP ${response.status}). Check your Desktop client credentials.`);
    const tokens = await response.json();
    if (typeof tokens.refresh_token !== 'string' || !tokens.refresh_token || /[\r\n]/.test(tokens.refresh_token))
      throw new Error('Google did not return a refresh token. Re-run and grant offline access.');
    if (!(tokens.scope ?? '').split(' ').includes(SCOPE))
      throw new Error('Permission gmail.send was not granted. Re-run and select the send email permission.');
    // Never print tokens or persist access tokens. The path is ignored by Git/Docker.
    await writeFile(outputPath, [
      '# Private Gmail credentials. Do not commit, screenshot or share this file.',
      '# MAIL_FROM must be the Google account you selected in the consent screen.',
      `MAIL_FROM=${from}`, `GMAIL_CLIENT_ID=${clientId}`, `GMAIL_CLIENT_SECRET=${clientSecret}`,
      `GMAIL_REFRESH_TOKEN=${tokens.refresh_token}`, '',
    ].join('\n'), { encoding: 'utf8', mode: 0o600, flag: 'wx' });
    console.log(`\nSaved credentials privately to: ${outputPath}`);
    console.log('Copy those four variables to the BACKEND service in Railway Variables. Do not paste them into chat.');
    console.log('If OAuth is External/Testing, the Gmail refresh token expires after 7 days; reauthorize before your demo.');
  } finally {
    clearTimeout(timer);
    server.close();
    server.closeAllConnections();
  }
}

if (process.argv[1] && import.meta.url === pathToFileURL(resolve(process.argv[1])).href) {
  if (process.argv.includes('--help')) {
    console.log('Run: node backend/scripts/gmail-authorize.mjs');
    console.log('Requires Node 22, a Desktop OAuth client, Gmail API and the sender added as a Test user.');
    console.log('Prompts privately for Client Secret, opens a loopback callback, and saves backend/.env.gmail.');
    console.log('No emails are sent. Never commit the output credentials.');
  } else main().catch((error) => {
    // No raw Google bodies, authorization codes, tokens or request objects.
    if (error.code === 'EEXIST') console.error('backend/.env.gmail already exists. Move it to a private backup outside the project, then run again.');
    else console.error(error.message);
    process.exitCode = 1;
  });
}
