#!/usr/bin/env node
/**
 * Hook PostToolUse (Edit|Write) : formate avec le Prettier du front
 * tout fichier .ts/.html/.scss modifié sous frontend/.
 * Reçoit le JSON de l'outil sur stdin. Ne bloque jamais Claude : en cas
 * de problème (Prettier absent, fichier hors front), il ne fait rien.
 */
import { execFileSync } from 'node:child_process';
import { existsSync } from 'node:fs';
import { join, relative, resolve } from 'node:path';

let entree = '';
for await (const morceau of process.stdin) entree += morceau;

const fichier = JSON.parse(entree || '{}')?.tool_input?.file_path;
const racine = process.env.CLAUDE_PROJECT_DIR ?? process.cwd();
const front = join(racine, 'frontend');
const prettier = join(front, 'node_modules', '.bin', 'prettier');

if (!fichier || !/\.(ts|html|scss)$/.test(fichier) || !existsSync(prettier)) process.exit(0);
const chemin = resolve(fichier);
if (relative(front, chemin).startsWith('..') || chemin.includes('node_modules')) process.exit(0);

execFileSync(prettier, ['--write', '--log-level', 'warn', chemin], { cwd: front, stdio: 'inherit' });
