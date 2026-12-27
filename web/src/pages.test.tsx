import { fireEvent, render, screen } from '@testing-library/react'
import { describe, expect, it, vi } from 'vitest'
import { GameSummaryPanel, StandingsTable } from './pages'

describe('read page components', () => {
  it('renders dense standings and opens a team from its row', () => {
    const onTeam = vi.fn()
    render(<StandingsTable rows={[{
      rank: 1, teamId: 7, abbreviation: 'NTH', name: 'North Stars', conference: 'West', division: 'North',
      gp: 10, wins: 7, losses: 2, otLosses: 1, points: 15, goalsFor: 31, goalsAgainst: 20,
      regulationWins: 6, regulationOvertimeWins: 7, headToHeadPointsPercentage: 0.5,
      l10Wins: 7, l10Losses: 2, l10OtLosses: 1,
    }]} onTeam={onTeam} />)

    expect(screen.getByText('L10')).toBeInTheDocument()
    expect(screen.getByText('7-2-1')).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: /North Stars/ }))
    expect(onTeam).toHaveBeenCalledWith(7)
  })

  it('shows scoring details and Three Stars with clickable players', () => {
    const onPlayer = vi.fn()
    const onTeam = vi.fn()
    render(<GameSummaryPanel game={{
      gameId: 9, date: '2026-10-01', phase: 'REGULAR_SEASON',
      home: { teamId: 1, abbreviation: 'HOM', name: 'Home' },
      away: { teamId: 2, abbreviation: 'AWY', name: 'Away' },
      homeScore: 2, awayScore: 1, wentToOvertime: false, wentToShootout: false,
      scoring: [{ period: 1, periodLabel: '1st', time: '4:15', scoringTeam: { teamId: 1, abbreviation: 'HOM', name: 'Home' },
        scorer: { playerId: 11, name: 'Ada Skater', position: 'C', nationality: 'CAN' },
        assists: [{ playerId: 12, name: 'Sam Helper', position: 'D', nationality: 'USA' }], strength: 'POWER_PLAY' }],
      threeStars: [{ rank: 1, playerId: 11, name: 'Ada Skater', position: 'C', nationality: 'CAN', goalie: false,
        team: { teamId: 1, abbreviation: 'HOM', name: 'Home' }, score: 2.5 }],
    }} onPlayer={onPlayer} onTeam={onTeam} />)

    expect(screen.getByText('Scoring summary')).toBeInTheDocument()
    expect(screen.getByText('4:15')).toBeInTheDocument()
    expect(screen.getByText('Power play')).toBeInTheDocument()
    expect(screen.getByText('Three Stars')).toBeInTheDocument()
    fireEvent.click(screen.getAllByRole('button', { name: 'Ada Skater' })[0])
    expect(onPlayer).toHaveBeenCalledWith(11)
  })
})
