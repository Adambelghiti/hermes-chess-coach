import type {
  CoachBrilliant,
  CoachCompare,
  CoachFollowUp,
  CoachInsights,
  CoachNarrative,
  CoachPuzzlesResponse,
  CoachTrainingPlan,
} from '../src/app/api/api.types';

export const DAY = '2026-12-05';
export const PREVIOUS_DAY = '2026-12-04';

const accountInfo = [
  { username: 'Adam3zwa', games: 7, flaggedMoves: 12 },
  { username: 'Adam_Rise', games: 5, flaggedMoves: 8 },
];

export const accountsResponse = {
  configured: true,
  accounts: accountInfo,
  refresh: {
    state: 'IDLE' as const,
    completed: 0,
    total: 0,
    message: 'Ready',
    startedAt: null,
    finishedAt: null,
    accounts: ['Adam3zwa', 'Adam_Rise'],
  },
};

export const insights: CoachInsights = {
  accounts: ['Adam3zwa', 'Adam_Rise'],
  generatedAt: '2026-12-06T08:00:00Z',
  date: DAY,
  games: 12,
  flaggedMoves: 20,
  minRating: null,
  maxRating: null,
  daily: {
    date: DAY,
    games: 12,
    mistakes: 9,
    blunders: 4,
    brilliantMoves: 2,
    averageCentipawnLoss: 41,
    worstGame: null,
  },
  radar: [
    { key: 'OPENING', label: 'Opening', count: 6, value: 30 },
    { key: 'TACTICS', label: 'Tactics', count: 9, value: 45 },
    { key: 'ENDGAME', label: 'Endgame', count: 5, value: 25 },
  ],
  openings: [
    { eco: 'B01', name: 'Scandinavian Defense', count: 4, games: 3, examples: ['Nxf7'] },
  ],
  moveNumbers: [{ key: '26-30', label: 'Moves 26-30', count: 4 }],
  phases: [{ phase: 'MIDDLEGAME', label: 'Middlegame', white: 7, black: 5 }],
  pieces: [{ key: 'KNIGHT', label: 'Knight', count: 6 }],
  squares: [{ key: 'f7', label: 'f7', count: 3 }],
  patterns: [{ key: 'HANGING_PIECE', label: 'Hanging piece', count: 2 }],
  trend: [
    {
      date: PREVIOUS_DAY,
      games: 9,
      moves: 320,
      mistakes: 11,
      blunders: 5,
      brilliantMoves: 1,
      averageCentipawnLoss: 48,
      mistakesPer100Moves: 5,
    },
    {
      date: DAY,
      games: 12,
      moves: 410,
      mistakes: 9,
      blunders: 4,
      brilliantMoves: 2,
      averageCentipawnLoss: 41,
      mistakesPer100Moves: 3.2,
    },
  ],
  baselineRadar: [
    { key: 'OPENING', label: 'Opening', count: 8, value: 34 },
    { key: 'TACTICS', label: 'Tactics', count: 11, value: 47 },
    { key: 'ENDGAME', label: 'Endgame', count: 4, value: 19 },
  ],
  trendDays: 30,
  repertoire: [
    {
      eco: 'B01',
      name: 'Scandinavian Defense',
      color: 'WHITE',
      games: 3,
      wins: 2,
      losses: 1,
      draws: 0,
      winRate: 67,
      averageCpl: 38,
      mistakes: 4,
      blunders: 1,
      mistakesPer100Moves: 2.4,
    },
  ],
  sessions: {
    timeClasses: [
      {
        timeClass: 'blitz',
        games: 8,
        wins: 5,
        losses: 3,
        draws: 0,
        winRate: 63,
        averageCpl: 39,
        mistakesPer100Moves: 2.8,
      },
    ],
    timeOfDay: [{ key: 'EVENING', label: 'Evening', count: 8 }],
    sessions: 3,
    averageSessionMinutes: 42,
    longestLossStreak: 2,
    blunderRateAfterThreeLosses: 6.1,
    overallBlunderRate: 4.2,
    insight: 'You blunder more after three straight losses — take a short break.',
  },
};

export const narrative: CoachNarrative = {
  date: DAY,
  source: 'RULE_BASED',
  headline: 'Slow down after a losing run',
  narrative: 'Your tactics radar is the weakest axis. Practise forcing moves before the clock drops.',
  drills: ['Solve three tactical puzzles', 'Review the Nxf7 sacrifice'],
  generatedAt: '2026-12-06T08:00:00Z',
  week: {
    from: '2026-11-29',
    to: DAY,
    games: 21,
    mistakes: 20,
    blunders: 9,
    brilliantMoves: 3,
    averageCentipawnLoss: 44,
    previousGames: 18,
    previousMistakes: 24,
    previousBlunders: 11,
    previousAverageCentipawnLoss: 51,
  },
};

export const trainingPlan: CoachTrainingPlan = {
  date: DAY,
  drills: [
    {
      id: 'TACTICS',
      axis: 'TACTICS',
      label: 'Tactics',
      description: 'Solve forcing-move puzzles before playing.',
      completedToday: false,
      completions: 4,
      streak: 2,
      currentShare: 45,
      nextDayShare: null,
    },
    {
      id: 'OPENING',
      axis: 'OPENING',
      label: 'Opening',
      description: 'Review the first ten moves of your worst opening.',
      completedToday: false,
      completions: 2,
      streak: 0,
      currentShare: 30,
      nextDayShare: 28,
    },
  ],
  completedToday: 0,
  streak: 2,
  longestStreak: 5,
};

export const completedTrainingPlan: CoachTrainingPlan = {
  ...trainingPlan,
  completedToday: 1,
  drills: trainingPlan.drills.map((drill) =>
    drill.id === 'TACTICS' ? { ...drill, completedToday: true, completions: 5, streak: 3 } : drill,
  ),
};

export const brilliants: CoachBrilliant[] = [
  {
    gameUrl: 'https://www.chess.com/game/live/1',
    account: 'Adam_Rise',
    color: 'WHITE',
    opponent: 'mantisshrimpp',
    opponentRating: 1510,
    result: 'WIN',
    playedAt: '2026-12-01T20:00:00Z',
    timeClass: 'blitz',
    moveNumber: 26,
    ply: 51,
    san: 'Nxf7',
    uci: 'g5f7',
    beforeFen: 'r5k1/5pp1/4p1np/2qpP1NQ/2b5/P6HR/5PPP/2R3K1 w - - 0 26',
    afterFen: 'r5k1/5Np1/4p1np/2qpP2Q/2b5/P6HR/5PPP/2R3K1 b - - 0 26',
    bestMove: 'g5f7',
    centipawns: 200,
    mateIn: null,
    sacrificeValue: 200,
    reason: 'Knight for a pawn: the full destination risk still wins material.',
  },
];

export const puzzles: CoachPuzzlesResponse = {
  puzzles: [
    {
      id: 'puzzle-1',
      gameUrl: 'https://www.chess.com/game/live/1',
      account: 'Adam_Rise',
      color: 'WHITE',
      opponent: 'mantisshrimpp',
      opponentRating: 1510,
      playedAt: '2026-12-01T20:00:00Z',
      moveNumber: 26,
      ply: 51,
      fen: 'r5k1/5pp1/4p1np/2qpP1NQ/2b5/P6HR/5PPP/2R3K1 w - - 0 26',
      playedSan: 'Nxf7',
      playedUci: 'g5f7',
      classification: 'BRILLIANT',
      centipawnLoss: 0,
      phase: 'MIDDLEGAME',
      patterns: ['SACRIFICE'],
      dueDate: DAY,
      attempts: 0,
      successes: 0,
      intervalDays: 0,
      due: true,
    },
  ],
  due: 1,
  total: 1,
};

export const followUp: CoachFollowUp = {
  question: 'How are my tactics?',
  answer: 'Tactics are your weakest axis this week. Start with the training plan, then re-check the radar.',
  source: 'RULE_BASED',
  topics: ['tactics'],
};

export function compareResponse(from: string, to: string): CoachCompare {
  const fromInsights: CoachInsights = {
    ...insights,
    date: from,
    games: 9,
    flaggedMoves: 24,
    daily: { ...insights.daily!, date: from, games: 9, averageCentipawnLoss: 48 },
  };
  const toInsights: CoachInsights = {
    ...insights,
    date: to,
    games: 12,
    flaggedMoves: 20,
    daily: { ...insights.daily!, date: to, games: 12, averageCentipawnLoss: 41 },
  };
  return { from, to, fromInsights, toInsights };
}
