#!/usr/bin/env node
// Deterministic D3 5v5 line shot-rate grid. Run from any directory:
//   node tooling/calibration/attempt_volume_grid.mjs
// It evaluates 3^4 values on seed 42, then reruns the best three on 42/123456.

import { spawnSync } from 'node:child_process';
import { cp, mkdir, readFile, writeFile, copyFile, access } from 'node:fs/promises';
import { writeFileSync } from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { performance } from 'node:perf_hooks';

const rootDefault = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '../..');
const keys = ['attempt_offence_coefficient', 'attempt_defence_coefficient', 'attempt_volume_multiplier', 'matchup_strength'];
const grid = {
  attempt_offence_coefficient: [0.06, 0.09, 0.12],
  attempt_defence_coefficient: [0.04, 0.07, 0.10],
  attempt_volume_multiplier: [0.90, 0.96, 1.02],
  matchup_strength: [0.25, 0.50, 0.75],
};
const units = ['F1', 'F2', 'F3', 'F4', 'D1', 'D2', 'D3'];
const targets = {
  F1: [31.249, 28.029], F2: [30.031, 28.410], F3: [28.705, 28.217],
  F4: [26.977, 28.319], D1: [28.582, 28.017], D2: [28.477, 28.654], D3: [27.681, 28.756],
};
const band = 1.5;
const biasGrid = { goal_logit_bias: [-0.08, 0.00, 0.08], power_play_goal_logit_bias: [0.00, 0.09, 0.18] };
const goalsTarget = 6.10458;
const ppTarget = 0.21276;
const ppRange = [0.19829, 0.22194];
const starTargets = { points_rank1: 142.14, points_rank5: 114.48, points_rank10: 103.32,
  points_rank25: 88.33, points_rank50: 76.43, players_100_plus: 12.29,
  top1_p60: 4.757, top5_p60: 4.309, top_defenseman_points: 91.83 };
const starGrid = { goal_shooter_high_end_coefficient: [0.02, 0.07, 0.12],
  shooter_high_end_scale: [0.44, 0.64, 0.84] };

function fail(message) { throw new Error(message); }
function run(command, cwd, timeoutMs, logFile) {
  const result = spawnSync(command[0], command.slice(1), {
    cwd, encoding: 'utf8', timeout: timeoutMs, maxBuffer: 64 * 1024 * 1024, windowsHide: true,
  });
  const output = `${result.stdout ?? ''}${result.stderr ?? ''}`;
  if (logFile) writeFileSync(logFile, output, 'utf8');
  if (result.error) fail(`${command[0]} failed: ${result.error.message}`);
  if (result.status !== 0) fail(`command exited ${result.status}: ${command.join(' ')}\n${output.slice(-5000)}`);
  return output;
}
function parseLines(output) {
  const rows = {};
  for (const line of output.split(/\r?\n/)) {
    if (!line.startsWith('D3_LINE|')) continue;
    const [, unit, seconds, shotsFor, shotsAgainst, sf60, sa60] = line.split('|');
    rows[unit] = { seconds: Number(seconds), shots_for: Number(shotsFor), shots_against: Number(shotsAgainst),
      sf60: Number(sf60), sa60: Number(sa60) };
  }
  if (units.some((unit) => !rows[unit]) || Object.keys(rows).length !== 7) fail(`expected seven D3_LINE rows, found ${Object.keys(rows)}`);
  return rows;
}
function parseGoalMetrics(output) {
  const metric = (prefix) => {
    const line = output.split(/\r?\n/).find((value) => value.startsWith(prefix));
    const match = line?.match(/\bsim\s+([-+0-9.]+)\s+target\s+([-+0-9.]+)/);
    if (!match) fail(`could not parse metric ${prefix}`);
    return { sim: Number(match[1]), target: Number(match[2]) };
  };
  const goals = metric('goals/game (both teams, shootout winners excluded)');
  const powerPlay = metric('PP %');
  const score = ((goals.sim - goalsTarget) / goalsTarget) ** 2 + ((powerPlay.sim - ppTarget) / ppTarget) ** 2;
  const pass = Math.abs(goals.sim - goalsTarget) <= goalsTarget * 0.10
    && powerPlay.sim >= ppRange[0] && powerPlay.sim <= ppRange[1];
  return { goals_per_game: goals, pp_conversion: powerPlay, score, pass };
}
function parseStarMetrics(output) {
  const distribution = output.match(/84-game points distribution: rank1=(\d+) rank5=(\d+) rank10=(\d+) rank25=(\d+) rank50=(\d+) players_100\+=(\d+)/);
  const p60 = output.match(/P\/60 top-1 sim ([0-9.]+) target ([0-9.]+); top-5 mean sim ([0-9.]+) target ([0-9.]+)/);
  const highest = output.match(/Highest-OVR forward: .*? points=(\d+) rank=(\d+)/);
  const topDefenseman = output.match(/Top D points sim (\d+) target mean ([0-9.]+)/);
  if (!distribution || !p60 || !highest || !topDefenseman) fail('could not parse the full-season star metrics');
  return { point_ranks: Object.fromEntries(['1', '5', '10', '25', '50'].map((rank, index) =>
    [rank, Number(distribution[index + 1])])), players_100_plus: Number(distribution[6]),
    top1_p60: Number(p60[1]), top1_p60_target: Number(p60[2]),
    top5_p60: Number(p60[3]), top5_p60_target: Number(p60[4]),
    highest_ovr_forward_points: Number(highest[1]), highest_ovr_forward_rank: Number(highest[2]),
    top_defenseman_points: Number(topDefenseman[1]), top_defenseman_points_target: Number(topDefenseman[2]) };
}
function starScore(metrics) {
  const values = { ...metrics.point_ranks, players_100_plus: metrics.players_100_plus,
    top1_p60: metrics.top1_p60, top5_p60: metrics.top5_p60, top_defenseman_points: metrics.top_defenseman_points };
  const targetsByKey = { '1': starTargets.points_rank1, '5': starTargets.points_rank5, '10': starTargets.points_rank10,
    '25': starTargets.points_rank25, '50': starTargets.points_rank50, players_100_plus: starTargets.players_100_plus,
    top1_p60: starTargets.top1_p60, top5_p60: starTargets.top5_p60,
    top_defenseman_points: starTargets.top_defenseman_points };
  const squared = Object.keys(targetsByKey).reduce((sum, key) => {
    const miss = (values[key] - targetsByKey[key]) / targetsByKey[key];
    return sum + miss * miss;
  }, 0);
  return squared + Math.max(0, metrics.highest_ovr_forward_rank - 3) ** 2 / 9;
}
function starPass(metrics) {
  const values = { ...metrics.point_ranks, players_100_plus: metrics.players_100_plus,
    top1_p60: metrics.top1_p60, top5_p60: metrics.top5_p60, top_defenseman_points: metrics.top_defenseman_points };
  const targetsByKey = { '1': starTargets.points_rank1, '5': starTargets.points_rank5, '10': starTargets.points_rank10,
    '25': starTargets.points_rank25, '50': starTargets.points_rank50, players_100_plus: starTargets.players_100_plus,
    top1_p60: starTargets.top1_p60, top5_p60: starTargets.top5_p60,
    top_defenseman_points: starTargets.top_defenseman_points };
  return Object.keys(targetsByKey).every((key) => Math.abs(values[key] - targetsByKey[key]) <= targetsByKey[key] * 0.10)
    && metrics.highest_ovr_forward_rank <= 3;
}
function score(rows) {
  const misses = [];
  for (const unit of units) {
    misses.push(rows[unit].sf60 - targets[unit][0], rows[unit].sa60 - targets[unit][1]);
  }
  return { score: misses.reduce((sum, value) => sum + value * value, 0), pass_band: misses.every((value) => Math.abs(value) <= band),
    max_abs_miss: Math.max(...misses.map(Math.abs)) };
}
function setValues(source, values) {
  let updated = source;
  for (const key of Object.keys(values)) {
    const pattern = new RegExp(`^(${key}\\s*=\\s*)[-+0-9.eE]+(\\s*(?:#.*)?)$`, 'm');
    const matches = updated.match(pattern);
    if (!matches) fail(`missing ${key} in gameplay.toml`);
    updated = updated.replace(pattern, `$1${values[key].toFixed(3)}$2`);
  }
  return updated;
}
function combinations(lists) {
  return lists.reduce((all, list) => all.flatMap((prefix) => list.map((item) => [...prefix, item])), [[]]);
}
function java(libDir, args, root, timeoutMs, logFile) {
  return run(['java', '-cp', path.join(libDir, '*'), 'com.hockeysim.cli.Main', ...args], root, timeoutMs, logFile);
}
async function exists(file) { try { await access(file); return true; } catch { return false; } }

async function main() {
  const argv = process.argv.slice(2);
  let root = rootDefault;
  let outputDir = 'data/calibration/attempt-volume-grid';
  let gridSeed = 42;
  let validationSeeds = [42, 123456];
  let timeoutSeconds = 900;
  let skipInstall = false;
  let dryRun = false;
  let step2Only = false;
  let step3Only = false;
  for (let i = 0; i < argv.length; i++) {
    if (argv[i] === '--root') root = path.resolve(argv[++i]);
    else if (argv[i] === '--output-dir') outputDir = argv[++i];
    else if (argv[i] === '--grid-seed') gridSeed = Number(argv[++i]);
    else if (argv[i] === '--validation-seeds') validationSeeds = [Number(argv[++i]), Number(argv[++i])];
    else if (argv[i] === '--timeout-seconds') timeoutSeconds = Number(argv[++i]);
    else if (argv[i] === '--skip-install') skipInstall = true;
    else if (argv[i] === '--dry-run') dryRun = true;
    else if (argv[i] === '--step2-only') step2Only = true;
    else if (argv[i] === '--step3-only') step3Only = true;
    else if (argv[i] === '--help' || argv[i] === '-h') {
      console.log('Usage: node tooling/calibration/attempt_volume_grid.mjs [--root PATH] [--output-dir PATH] [--grid-seed N] [--validation-seeds A B] [--timeout-seconds N] [--skip-install] [--dry-run] [--step2-only] [--step3-only]');
      return;
    } else fail(`unknown argument ${argv[i]}`);
  }
  if (dryRun) {
    console.log(`grid candidates=${combinations(keys.map((key) => grid[key])).length}`);
    console.log(JSON.stringify(grid, null, 2));
    return;
  }
  root = path.resolve(root);
  outputDir = path.isAbsolute(outputDir) ? outputDir : path.resolve(root, outputDir);
  await mkdir(outputDir, { recursive: true });
  const engineDir = path.join(root, 'engine');
  const cliDir = path.join(engineDir, 'cli', 'build', 'install', 'cli');
  const libDir = path.join(cliDir, 'lib');
  const timeoutMs = timeoutSeconds * 1000;
  if (!skipInstall) {
    const gradle = path.join(engineDir, process.platform === 'win32' ? 'gradlew.bat' : 'gradlew');
    if (process.platform === 'win32') {
      run(['cmd.exe', '/d', '/s', '/c', `"${gradle}" :cli:installDist`], engineDir, timeoutMs, path.join(outputDir, 'install.log'));
    } else {
      run([gradle, ':cli:installDist'], engineDir, timeoutMs, path.join(outputDir, 'install.log'));
    }
  }
  if (!(await exists(libDir))) fail(`CLI distribution missing: ${libDir}`);

  const paramsDir = path.join(outputDir, 'params');
  if (!(await exists(paramsDir))) await cp(path.join(root, 'params'), paramsDir, { recursive: true });
  const baseSaves = new Map();
  const seeds = [...new Set([gridSeed, ...validationSeeds])].sort((a, b) => a - b);
  for (const seed of seeds) {
    const base = path.join(outputDir, `base-seed-${seed}.sqlite`);
    if (!(await exists(base))) {
      java(libDir, ['create', 'league', '--seed', String(seed), '--start-year', '2026', '--params', paramsDir, '--out', base],
        root, timeoutMs, path.join(outputDir, `create-seed-${seed}.log`));
    }
    baseSaves.set(seed, base);
  }

  const gameplayPath = path.join(paramsDir, 'tuned', 'gameplay.toml');
  const baseline = await readFile(path.join(root, 'params', 'tuned', 'gameplay.toml'), 'utf8');
  const runOne = async (label, seed, values) => {
    await writeFile(gameplayPath, setValues(baseline, values), 'utf8');
    const save = path.join(outputDir, 'run.sqlite');
    await copyFile(baseSaves.get(seed), save);
    const log = path.join(outputDir, `${label}-seed-${seed}.log`);
    const started = performance.now();
    const output = java(libDir, ['simulate', 'season', save, '--params', paramsDir, '--report-only'], root, timeoutMs, log);
    const elapsed = (performance.now() - started) / 1000;
    const rows = parseLines(output);
    return { label, seed, values, rows, ...score(rows), elapsed_seconds: elapsed };
  };

  if (step2Only) {
    const previous = JSON.parse(await readFile(path.join(outputDir, 'summary.json'), 'utf8'));
    const candidateScores = new Map();
    for (const result of previous.validation) {
      const id = keys.map((key) => result.values[key]).join('|');
      const value = candidateScores.get(id) ?? { values: result.values, scores: [] };
      value.scores.push(result.score);
      candidateScores.set(id, value);
    }
    const lineWinner = previous.winner?.values ?? [...candidateScores.values()].sort((a, b) => a.scores.reduce((x, y) => x + y, 0)
      - b.scores.reduce((x, y) => x + y, 0))[0]?.values;
    if (!lineWinner) fail('stage 1 summary has no two-seed validation records');
    const biasValues = combinations(Object.values(biasGrid));
    const step2 = [];
    for (let index = 0; index < biasValues.length; index++) {
      const values = { ...lineWinner, goal_logit_bias: biasValues[index][0], power_play_goal_logit_bias: biasValues[index][1] };
      await writeFile(gameplayPath, setValues(baseline, values), 'utf8');
      const save = path.join(outputDir, 'run.sqlite');
      await copyFile(baseSaves.get(gridSeed), save);
      const log = path.join(outputDir, `bias-${String(index + 1).padStart(2, '0')}-seed-${gridSeed}.log`);
      const started = performance.now();
      const output = java(libDir, ['simulate', 'season', save, '--params', paramsDir, '--report-only'], root, timeoutMs, log);
      const result = { label: `bias-${String(index + 1).padStart(2, '0')}`, seed: gridSeed, values,
        ...parseGoalMetrics(output), rows: parseLines(output), elapsed_seconds: (performance.now() - started) / 1000 };
      step2.push(result);
      await writeFile(path.join(outputDir, 'bias-grid-results.json'), JSON.stringify(step2, null, 2), 'utf8');
      console.log(`bias ${index + 1}/9 score=${result.score.toFixed(6)} pass=${result.pass} `
        + `goals=${result.goals_per_game.sim.toFixed(5)} pp=${result.pp_conversion.sim.toFixed(5)} elapsed=${result.elapsed_seconds.toFixed(1)}s`);
    }
    const top = [...step2].sort((a, b) => a.score - b.score).slice(0, 3);
    const validation = [];
    for (let index = 0; index < top.length; index++) {
      for (const seed of validationSeeds) {
        await writeFile(gameplayPath, setValues(baseline, top[index].values), 'utf8');
        const save = path.join(outputDir, 'run.sqlite');
        await copyFile(baseSaves.get(seed), save);
        const log = path.join(outputDir, `bias-best-${index + 1}-seed-${seed}.log`);
        const started = performance.now();
        const output = java(libDir, ['simulate', 'season', save, '--params', paramsDir, '--report-only'], root, timeoutMs, log);
        const result = { label: `bias-best-${index + 1}`, seed, values: top[index].values,
          ...parseGoalMetrics(output), rows: parseLines(output), elapsed_seconds: (performance.now() - started) / 1000 };
        validation.push(result);
        await writeFile(path.join(outputDir, 'bias-best-three-validation.json'), JSON.stringify(validation, null, 2), 'utf8');
        console.log(`bias validation best-${index + 1} seed=${seed} score=${result.score.toFixed(6)} pass=${result.pass} `
          + `goals=${result.goals_per_game.sim.toFixed(5)} pp=${result.pp_conversion.sim.toFixed(5)} elapsed=${result.elapsed_seconds.toFixed(1)}s`);
      }
    }
    const validatedBiases = new Map();
    for (const result of validation) {
      const id = `${result.values.goal_logit_bias}|${result.values.power_play_goal_logit_bias}`;
      const item = validatedBiases.get(id) ?? { values: result.values, results: [] };
      item.results.push(result);
      validatedBiases.set(id, item);
    }
    const winner = [...validatedBiases.values()].map((item) => ({
      values: item.values, results: item.results,
      mean_score: item.results.reduce((sum, result) => sum + result.score, 0) / item.results.length,
      pass_all_seeds: item.results.every((result) => result.pass),
      mean_goals: item.results.reduce((sum, result) => sum + result.goals_per_game.sim, 0) / item.results.length,
      mean_pp: item.results.reduce((sum, result) => sum + result.pp_conversion.sim, 0) / item.results.length,
    })).sort((a, b) => a.mean_score - b.mean_score)[0];
    const starResults = [];
    for (const result of winner.results) {
      const log = await readFile(path.join(outputDir, `${result.label}-seed-${result.seed}.log`), 'utf8');
      starResults.push({ seed: result.seed, ...parseStarMetrics(log) });
    }
    const meanStar = {
      point_ranks: Object.fromEntries(['1', '5', '10', '25', '50'].map((rank) => [rank,
        starResults.reduce((sum, item) => sum + item.point_ranks[rank], 0) / starResults.length])),
      players_100_plus: starResults.reduce((sum, item) => sum + item.players_100_plus, 0) / starResults.length,
      top1_p60: starResults.reduce((sum, item) => sum + item.top1_p60, 0) / starResults.length,
      top5_p60: starResults.reduce((sum, item) => sum + item.top5_p60, 0) / starResults.length,
      top_defenseman_points: starResults.reduce((sum, item) => sum + item.top_defenseman_points, 0) / starResults.length,
    };
    const numericStarPass = Object.entries(starTargets).every(([key, target]) => {
      const value = key.startsWith('points_rank') ? meanStar.point_ranks[key.slice('points_rank'.length)] : meanStar[key];
      return Math.abs(value - target) <= target * 0.10;
    });
    const starPass = numericStarPass && starResults.every((item) => item.highest_ovr_forward_rank <= 3);
    await writeFile(path.join(outputDir, 'bias-summary.json'), JSON.stringify({ line_winner: lineWinner,
      grid: biasGrid, goals_target: goalsTarget, pp_target: ppTarget, pp_range: ppRange, top_three: top,
      validation, winner, star_results: starResults, star_mean: meanStar, star_targets: starTargets,
      star_pass: starPass }, null, 2), 'utf8');
    return;
  }

  if (step3Only) {
    const biasSummary = JSON.parse(await readFile(path.join(outputDir, 'bias-summary.json'), 'utf8'));
    const baseValues = biasSummary.winner.values;
    const starCombos = combinations(Object.values(starGrid));
    const firstPass = [];
    for (let index = 0; index < starCombos.length; index++) {
      const values = { ...baseValues, goal_shooter_high_end_coefficient: starCombos[index][0],
        shooter_high_end_scale: starCombos[index][1] };
      await writeFile(gameplayPath, setValues(baseline, values), 'utf8');
      const save = path.join(outputDir, 'run.sqlite');
      await copyFile(baseSaves.get(gridSeed), save);
      const label = `star-${String(index + 1).padStart(2, '0')}`;
      const logPath = path.join(outputDir, `${label}-seed-${gridSeed}.log`);
      const started = performance.now();
      const output = java(libDir, ['simulate', 'season', save, '--params', paramsDir, '--report-only'], root, timeoutMs, logPath);
      const metrics = parseStarMetrics(output);
      const result = { label, seed: gridSeed, values, metrics, score: starScore(metrics), pass: starPass(metrics),
        elapsed_seconds: (performance.now() - started) / 1000 };
      firstPass.push(result);
      await writeFile(path.join(outputDir, 'star-grid-results.json'), JSON.stringify(firstPass, null, 2), 'utf8');
      console.log(`star ${index + 1}/9 score=${result.score.toFixed(6)} pass=${result.pass} elapsed=${result.elapsed_seconds.toFixed(1)}s`);
    }
    const top = [...firstPass].sort((a, b) => a.score - b.score).slice(0, 3);
    const validation = [];
    for (let index = 0; index < top.length; index++) {
      for (const seed of validationSeeds) {
        await writeFile(gameplayPath, setValues(baseline, top[index].values), 'utf8');
        const save = path.join(outputDir, 'run.sqlite');
        await copyFile(baseSaves.get(seed), save);
        const label = `star-best-${index + 1}`;
        const logPath = path.join(outputDir, `${label}-seed-${seed}.log`);
        const started = performance.now();
        const output = java(libDir, ['simulate', 'season', save, '--params', paramsDir, '--report-only'], root, timeoutMs, logPath);
        const metrics = parseStarMetrics(output);
        const result = { label, seed, values: top[index].values, metrics, score: starScore(metrics), pass: starPass(metrics),
          elapsed_seconds: (performance.now() - started) / 1000 };
        validation.push(result);
        await writeFile(path.join(outputDir, 'star-best-three-validation.json'), JSON.stringify(validation, null, 2), 'utf8');
        console.log(`star validation best-${index + 1} seed=${seed} score=${result.score.toFixed(6)} pass=${result.pass} elapsed=${result.elapsed_seconds.toFixed(1)}s`);
      }
    }
    const grouped = new Map();
    for (const result of validation) {
      const id = `${result.values.goal_shooter_high_end_coefficient}|${result.values.shooter_high_end_scale}`;
      const item = grouped.get(id) ?? { values: result.values, results: [] };
      item.results.push(result);
      grouped.set(id, item);
    }
    const winner = [...grouped.values()].map((item) => ({ values: item.values, results: item.results,
      mean_score: item.results.reduce((sum, result) => sum + result.score, 0) / item.results.length,
      pass_all_seeds: item.results.every((result) => result.pass) })).sort((a, b) => a.mean_score - b.mean_score)[0];
    await writeFile(path.join(outputDir, 'star-summary.json'), JSON.stringify({ base_values: baseValues,
      grid: starGrid, targets: starTargets, first_pass: firstPass, validation, winner }, null, 2), 'utf8');
    return;
  }

  const started = performance.now();
  const resultsPath = path.join(outputDir, 'grid-results.json');
  const firstPass = await exists(resultsPath) ? JSON.parse(await readFile(resultsPath, 'utf8')) : [];
  const combos = combinations(keys.map((key) => grid[key]));
  for (let index = 0; index < combos.length; index++) {
    const values = Object.fromEntries(keys.map((key, position) => [key, combos[index][position]]));
    if (firstPass.some((result) => keys.every((key) => result.values[key] === values[key]))) {
      console.log(`grid ${index + 1}/81 already saved, skipping`);
      continue;
    }
    const result = await runOne(`grid-${String(index + 1).padStart(2, '0')}`, gridSeed, values);
    firstPass.push(result);
    await writeFile(path.join(outputDir, 'grid-results.json'), JSON.stringify(firstPass, null, 2), 'utf8');
    console.log(`grid ${index + 1}/81 score=${result.score.toFixed(4)} band=${result.pass_band} elapsed=${result.elapsed_seconds.toFixed(1)}s ${JSON.stringify(values)}`);
  }
  const best = [...firstPass].sort((a, b) => a.score - b.score || keys.map((key) => a.values[key] - b.values[key]).find((n) => n !== 0) || 0).slice(0, 3);
  const validation = [];
  for (let index = 0; index < best.length; index++) {
    for (const seed of validationSeeds) {
      const result = await runOne(`best-${index + 1}`, seed, best[index].values);
      validation.push(result);
      await writeFile(path.join(outputDir, 'best-three-validation.json'), JSON.stringify(validation, null, 2), 'utf8');
      console.log(`validation best-${index + 1} seed=${seed} score=${result.score.toFixed(4)} band=${result.pass_band} elapsed=${result.elapsed_seconds.toFixed(1)}s`);
    }
  }
  const validated = new Map();
  for (const result of validation) {
    const id = keys.map((key) => result.values[key]).join('|');
    const item = validated.get(id) ?? { values: result.values, results: [] };
    item.results.push(result);
    validated.set(id, item);
  }
  const winner = [...validated.values()].map((item) => {
    const rows = Object.fromEntries(units.map((unit) => [unit, {
      sf60: item.results.reduce((sum, result) => sum + result.rows[unit].sf60, 0) / item.results.length,
      sa60: item.results.reduce((sum, result) => sum + result.rows[unit].sa60, 0) / item.results.length,
    }]));
    return { values: item.values, rows, results: item.results, ...score(rows) };
  }).sort((a, b) => a.score - b.score)[0];
  const summary = { grid, targets, line_band_per_metric: band, grid_seed: gridSeed, validation_seeds: validationSeeds,
    best_three: best, validation, winner, total_elapsed_seconds: (performance.now() - started) / 1000 };
  await writeFile(path.join(outputDir, 'summary.json'), JSON.stringify(summary, null, 2), 'utf8');
  console.log(`total elapsed=${summary.total_elapsed_seconds.toFixed(1)}s output=${outputDir}`);
}

main().catch((error) => { console.error(error.stack ?? error); process.exitCode = 1; });
