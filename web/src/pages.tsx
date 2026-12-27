import type { GameSummary, PlayerPage, ScheduleGame, Standing, TeamRoster } from './api'
import { flexRender, getCoreRowModel, useReactTable, type ColumnDef } from '@tanstack/react-table'
import { CountryFlag } from './CountryFlag'

export function StandingsTable({ rows, onTeam }: { rows: Standing[]; onTeam: (teamId: number) => void }) {
  const columns: ColumnDef<Standing>[] = [
    { accessorKey: 'rank', header: '#' },
    { id: 'team', header: 'Team', cell: ({ row }) => <TeamLink team={row.original} onClick={() => onTeam(row.original.teamId)} /> },
    { accessorKey: 'gp', header: 'GP' }, { accessorKey: 'wins', header: 'W' },
    { accessorKey: 'losses', header: 'L' }, { accessorKey: 'otLosses', header: 'OTL' },
    { accessorKey: 'points', header: 'Pts' }, { accessorKey: 'goalsFor', header: 'GF' },
    { accessorKey: 'goalsAgainst', header: 'GA' },
    { id: 'lastTen', header: 'L10', accessorFn: (team) => `${team.l10Wins}-${team.l10Losses}-${team.l10OtLosses}` },
  ]
  const table = useReactTable({ data: rows, columns, getCoreRowModel: getCoreRowModel() })
  return <div className="table-wrap"><table>
    <thead>{table.getHeaderGroups().map((group) => <tr key={group.id}>{group.headers.map((header) =>
      <th key={header.id}>{header.isPlaceholder ? null : flexRender(header.column.columnDef.header, header.getContext())}</th>)}</tr>)}</thead>
    <tbody>{table.getRowModel().rows.map((row) => <tr key={row.id}>{row.getVisibleCells().map((cell) =>
      <td key={cell.id}>{flexRender(cell.column.columnDef.cell, cell.getContext())}</td>)}</tr>)}</tbody>
  </table></div>
}

export function ScheduleTable({ games, onTeam, onGame }: {
  games: ScheduleGame[]; onTeam: (teamId: number) => void; onGame: (gameId: number) => void
}) {
  return <div className="table-wrap"><table>
    <thead><tr><th>Date</th><th>Matchup</th><th>Result</th><th>Phase</th></tr></thead>
    <tbody>{games.map((game) => <tr key={game.gameId}>
      <td>{game.date}</td>
      <td className="matchup"><TeamLink team={game.away} onClick={() => onTeam(game.away.teamId)} /> <span>@</span> <TeamLink team={game.home} onClick={() => onTeam(game.home.teamId)} /></td>
      <td>{game.status === 'FINAL'
        ? <button className="text-button" onClick={() => onGame(game.gameId)}>{game.awayScore}–{game.homeScore}{game.wentToShootout ? ' SO' : game.wentToOvertime ? ' OT' : ''}</button>
        : <span className="muted">Scheduled</span>}</td>
      <td>{game.phase === 'PLAYOFF' ? 'Playoffs' : 'Regular season'}</td>
    </tr>)}</tbody>
  </table></div>
}

export function GameSummaryPanel({ game, onPlayer, onTeam }: {
  game: GameSummary; onPlayer: (playerId: number) => void; onTeam: (teamId: number) => void
}) {
  return <div className="detail-stack">
    <section className="scoreboard">
      <div><button className="text-button score-team" onClick={() => onTeam(game.away.teamId)}>{game.away.abbreviation} <span>{game.away.name}</span></button><strong>{game.awayScore}</strong></div>
      <div><button className="text-button score-team" onClick={() => onTeam(game.home.teamId)}>{game.home.abbreviation} <span>{game.home.name}</span></button><strong>{game.homeScore}</strong></div>
      <p>{game.date} · {game.phase === 'PLAYOFF' ? 'Playoffs' : 'Regular season'}{game.wentToShootout ? ' · Shootout' : game.wentToOvertime ? ' · Overtime' : ''}</p>
    </section>
    <section className="detail-panel">
      <div className="panel-title"><div><p className="eyebrow">GOALS</p><h2>Scoring summary</h2></div></div>
      {game.scoring.length ? <div className="table-wrap"><table><thead><tr><th>Period</th><th>Time</th><th>Team</th><th>Scorer</th><th>Assists</th><th>Strength</th></tr></thead>
        <tbody>{game.scoring.map((goal, index) => <tr key={`${goal.period}-${goal.time}-${index}`}>
          <td>{goal.periodLabel}</td><td>{goal.time}</td><td>{goal.scoringTeam.abbreviation}</td>
          <td><button className="text-button player-cell" onClick={() => onPlayer(goal.scorer.playerId)}><CountryFlag nationality={goal.scorer.nationality}/>{goal.scorer.name}</button></td>
          <td>{goal.assists.length ? goal.assists.map((assist, i) => <span key={assist.playerId}>{i > 0 ? ', ' : ''}<button className="text-button player-cell" onClick={() => onPlayer(assist.playerId)}><CountryFlag nationality={assist.nationality}/>{assist.name}</button></span>) : '—'}</td>
          <td>{strengthLabel(goal.strength)}</td>
        </tr>)}</tbody></table></div> : <p className="state-message">No scoring events recorded.</p>}
    </section>
    <section className="detail-panel"><div className="panel-title"><div><p className="eyebrow">GAME HONOURS</p><h2>Three Stars</h2></div></div>
      {game.threeStars.length ? <ol className="stars-list">{game.threeStars.map((star) => <li key={star.rank}>
        <span className="star-rank">{star.rank}</span><div><button className="text-button player-cell" onClick={() => onPlayer(star.playerId)}><CountryFlag nationality={star.nationality}/>{star.name}</button>
          <span className="star-meta">{star.position}{star.goalie ? ' · G' : ''}{star.team ? ` · ${star.team.abbreviation}` : ''}</span></div>
      </li>)}</ol> : <p className="state-message">Three Stars are not available.</p>}
    </section>
  </div>
}

export function TeamRosterPanel({ roster, onPlayer }: { roster: TeamRoster; onPlayer: (playerId: number) => void }) {
  return <section className="detail-panel">
    <div className="panel-title"><div><p className="eyebrow">{roster.team.abbreviation} / {roster.season}</p><h2>Team roster</h2></div><span className="table-note">{roster.players.length} PLAYERS</span></div>
    <div className="table-wrap"><table><thead><tr><th>#</th><th>Player</th><th>Pos</th><th>Status</th><th>OVR</th><th>Archetype</th></tr></thead>
      <tbody>{roster.players.map((player) => <tr key={player.playerId}><td>{player.jerseyNumber}</td>
        <td><button className="text-button player-cell" onClick={() => onPlayer(player.playerId)}><CountryFlag nationality={player.nationality}/>{player.name}</button></td>
        <td>{player.position}</td><td>{player.status}</td><td>{player.ovr ?? '—'}</td>
        <td>{player.archetypes.map((entry) => entry.name).join(' / ') || '—'}</td></tr>)}</tbody></table></div>
  </section>
}

export function PlayerProfilePanel({ page }: { page: PlayerPage }) {
  const { player, bio } = page
  return <div className="detail-stack">
    <section className="player-hero"><div><p className="eyebrow">PLAYER PROFILE · #{bio.jerseyNumber}</p><h2 className="player-cell"><CountryFlag nationality={player.nationality}/>{player.name}</h2><p className="subhead">{player.position}{bio.secondaryPosition ? ` / ${bio.secondaryPosition}` : ''} · {bio.ovr == null ? 'OVR —' : `OVR ${bio.ovr}`}</p></div>
      <div className="player-bio-grid"><span>{bio.nationality}</span><span>{bio.birthplaceCity}{bio.birthplaceRegion ? `, ${bio.birthplaceRegion}` : ''}</span><span>{bio.heightCm} cm · {bio.weightKg} kg</span><span>Shoots {bio.shoots}</span></div>
    </section>
    <section className="detail-panel"><div className="panel-title"><div><p className="eyebrow">PLAYER STYLE</p><h2>Archetype mix</h2></div></div>
      <div className="archetype-list">{page.archetypes.map((entry) => <div className="archetype-row" key={entry.name}><span>{entry.name}</span><div className="archetype-track"><i style={{ width: `${Math.round(entry.share * 100)}%` }} /></div><b>{Math.round(entry.share * 100)}%</b></div>)}
        {!page.archetypes.length && <p className="state-message">No archetype data.</p>}</div>
    </section>
    <section className="detail-panel"><div className="panel-title"><div><p className="eyebrow">NHL</p><h2>Season stats</h2></div></div>
      {page.seasonStats.length ? <div className="table-wrap"><table><thead><tr><th>Season</th><th>Team</th><th>GP</th><th>G</th><th>A</th><th>PTS</th><th>+/-</th><th>W-L-OTL</th><th>SV%</th></tr></thead>
        <tbody>{page.seasonStats.map((stats, index) => <tr key={`${stats.season}-${stats.team.teamId}-${index}`}><td>{stats.season}</td><td>{stats.team.abbreviation}</td><td>{stats.games}</td><td>{stats.goals}</td><td>{stats.assists}</td><td>{stats.points}</td><td>{stats.plusMinus}</td><td>{stats.wins}-{stats.losses}-{stats.overtimeLosses}</td><td>{stats.shotsAgainst ? stats.savePercentage.toFixed(3) : '—'}</td></tr>)}</tbody></table></div> : <p className="state-message">No season stats yet.</p>}
    </section>
  </div>
}

function TeamLink({ team, onClick }: { team: { teamId: number; abbreviation: string; name: string }; onClick: () => void }) {
  return <button className="team-link" onClick={onClick}><b>{team.abbreviation}</b><span>{team.name}</span></button>
}

function strengthLabel(strength: string) {
  return ({ EVEN_STRENGTH: 'Even strength', POWER_PLAY: 'Power play', SHORT_HANDED: 'Short handed', EMPTY_NET: 'Empty net' } as Record<string, string>)[strength] ?? strength
}
