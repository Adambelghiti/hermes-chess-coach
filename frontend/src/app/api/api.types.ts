export interface CoachStatus {
  application?: string;
  status?: string;
  /**
   * CONFIGURED only when the backend resolved a Stockfish binary.
   * Older servers may omit this field entirely.
   */
  engine?: 'CONFIGURED' | 'NOT_CONFIGURED' | string;
  version?: string;
}

export type ReviewJobState =
  | 'QUEUED'
  | 'RUNNING'
  | 'SUCCEEDED'
  | 'FAILED'
  | 'CANCELLED'
  | 'TIMED_OUT';

export interface ReviewError {
  status: number;
  code: string;
  message: string;
}

export interface ReviewJobResponse {
  id: string;
  state: ReviewJobState;
  submittedAt?: string;
  startedAt?: string | null;
  finishedAt?: string | null;
  deadlineAt?: string | null;
  error?: ReviewError | null;
}

export interface JobStatusResponse {
  id: string;
  state: ReviewJobState;
  error?: ReviewError | null;
}

export type MoveClassification =
  | 'BRILLIANT'
  | 'BEST'
  | 'EXCELLENT'
  | 'GOOD'
  | 'INACCURACY'
  | 'MISTAKE'
  | 'BLUNDER';

export interface BrilliantDetails {
  brilliant: boolean;
  reason: string | null;
  sacrificeValue: number | null;
}

export interface MoveAnalysis {
  bestMove: string;
  beforeEvaluation: number | null;
  afterEvaluation: number | null;
  beforeMateIn: number | null;
  afterMateIn: number | null;
  centipawnLoss: number | null;
  beforeExpectedPoints: number;
  afterExpectedPoints: number;
  expectedPointsLoss: number;
  classification: MoveClassification | null;
}

export interface PlayedMove {
  ply: number;
  moveNumber: number;
  color: 'WHITE' | 'BLACK';
  playerName: string | null;
  playerRating: number | null;
  uci: string;
  san: string;
  beforeFen: string;
  afterFen: string;
}

export interface AnalyzedMove {
  move: PlayedMove;
  analysis: MoveAnalysis | null;
  brilliantDetails?: BrilliantDetails | null;
}

export interface PlayerStatistics {
  color: 'WHITE' | 'BLACK';
  playerName: string | null;
  playerRating: number | null;
  moveCount: number;
  classificationCounts: Partial<Record<MoveClassification, number>>;
  centipawnLossCount: number;
  averageCentipawnLoss: number | null;
  expectedPointsLossCount: number;
  averageExpectedPointsLoss: number | null;
}

export interface GameStatistics {
  white: PlayerStatistics;
  black: PlayerStatistics;
}

export interface ReviewResult {
  moveCount: number;
  positions: string[];
  moves: AnalyzedMove[];
  statistics: GameStatistics;
}

/* ------------------------------------------------------------------ */
/* Chess.com player import                                             */
/* ------------------------------------------------------------------ */

export interface PlayerProfile {
  username: string | null;
  title: string | null;
  url: string | null;
}

export interface PlayerArchives {
  archives: string[];
}

export interface PlayerGamePlayer {
  username: string | null;
  rating: number | null;
  result: string | null;
}

/** Backend JSON keeps Chess.com's snake_case `time_class` field. */
export interface PlayerGame {
  url: string | null;
  pgn: string | null;
  time_class: string | null;
  white: PlayerGamePlayer;
  black: PlayerGamePlayer;
}

export interface PlayerGames {
  games: PlayerGame[];
}

/* ------------------------------------------------------------------ */
/* Coach accounts, insights and practice                               */
/* ------------------------------------------------------------------ */

export type CoachRefreshState = 'IDLE' | 'RUNNING' | 'SUCCEEDED' | 'FAILED';

export interface CoachRefreshStatus {
  state: CoachRefreshState;
  completed: number;
  total: number;
  message: string | null;
  startedAt: string | null;
  finishedAt: string | null;
  accounts: string[];
}

export interface CoachAccountInfo {
  username: string;
  games: number;
  flaggedMoves: number;
}

export interface CoachAccountsResponse {
  configured: boolean;
  accounts: CoachAccountInfo[];
  refresh: CoachRefreshStatus;
}

export interface CoachCount {
  key: string;
  label: string;
  count: number;
}

export interface CoachOpeningInsight {
  eco: string;
  name: string;
  count: number;
  games: number;
  examples: string[];
}

export interface CoachPhaseInsight {
  phase: 'OPENING' | 'MIDDLEGAME' | 'ENDGAME' | string;
  label: string;
  white: number;
  black: number;
}

export interface CoachWorstGame {
  url: string | null;
  account: string | null;
  color: 'WHITE' | 'BLACK' | string | null;
  opponent: string | null;
  opponentRating: number | null;
  result: string | null;
  playedAt: string | null;
  moveCount: number;
  blunders: number;
  averageCentipawnLoss: number;
}

export interface CoachDailySummary {
  date: string;
  games: number;
  mistakes: number;
  blunders: number;
  brilliantMoves: number;
  averageCentipawnLoss: number | null;
  worstGame: CoachWorstGame | null;
}

export interface CoachRadarMetric {
  key: string;
  label: string;
  count: number;
  value: number;
}

export interface CoachTrendPoint {
  date: string;
  games: number;
  moves: number;
  mistakes: number;
  blunders: number;
  brilliantMoves: number;
  averageCentipawnLoss: number | null;
  mistakesPer100Moves: number | null;
}

export interface CoachPuzzle {
  id: string;
  gameUrl: string | null;
  account: string | null;
  color: 'WHITE' | 'BLACK' | string | null;
  opponent: string | null;
  opponentRating: number | null;
  playedAt: string | null;
  moveNumber: number;
  ply: number;
  fen: string;
  playedSan: string;
  playedUci: string;
  classification: string;
  centipawnLoss: number | null;
  phase: string | null;
  patterns: string[];
  dueDate: string | null;
  attempts: number;
  successes: number;
  intervalDays: number;
  due: boolean;
}

export interface CoachOpeningReport {
  eco: string;
  name: string;
  color: string;
  games: number;
  wins: number;
  losses: number;
  draws: number;
  winRate: number;
  averageCpl: number | null;
  mistakes: number;
  blunders: number;
  mistakesPer100Moves: number | null;
}

export interface CoachTimeClassSplit {
  timeClass: string;
  games: number;
  wins: number;
  losses: number;
  draws: number;
  winRate: number;
  averageCpl: number | null;
  mistakesPer100Moves: number | null;
}

export interface CoachSessionReport {
  timeClasses: CoachTimeClassSplit[];
  timeOfDay: CoachCount[];
  sessions: number;
  averageSessionMinutes: number;
  longestLossStreak: number;
  blunderRateAfterThreeLosses: number | null;
  overallBlunderRate: number | null;
  insight: string;
}

export interface CoachBrilliant {
  gameUrl: string | null;
  account: string | null;
  color: 'WHITE' | 'BLACK' | string | null;
  opponent: string | null;
  opponentRating: number | null;
  result: string | null;
  playedAt: string | null;
  timeClass: string | null;
  moveNumber: number;
  ply: number;
  san: string;
  uci: string;
  beforeFen: string;
  afterFen: string;
  bestMove: string | null;
  centipawns: number | null;
  mateIn: number | null;
  sacrificeValue: number | null;
  reason: string | null;
}

export interface CoachCompare {
  from: string;
  to: string;
  fromInsights: CoachInsights;
  toInsights: CoachInsights;
}

export interface CoachTrainingDrill {
  id: string;
  axis: string | null;
  label: string;
  description: string;
  completedToday: boolean;
  completions: number;
  streak: number;
  currentShare: number | null;
  nextDayShare: number | null;
}

export interface CoachTrainingPlan {
  date: string;
  drills: CoachTrainingDrill[];
  completedToday: number;
  streak: number;
  longestStreak: number;
}

export interface CoachPuzzlesResponse {
  puzzles: CoachPuzzle[];
  due: number;
  total: number;
}

export interface CoachPuzzleAttempt {
  id: string;
  correct: boolean;
  playedUci: string;
  bestMove: string;
  line: string[];
  lineSan: string[];
  centipawns: number | null;
  mateIn: number | null;
  message: string;
  puzzle: CoachPuzzle;
}

export interface CoachWeekComparison {
  from: string;
  to: string;
  games: number;
  mistakes: number;
  blunders: number;
  brilliantMoves: number;
  averageCentipawnLoss: number | null;
  previousGames: number;
  previousMistakes: number;
  previousBlunders: number;
  previousAverageCentipawnLoss: number | null;
}

export interface CoachNarrative {
  date: string | null;
  source: 'AI' | 'RULE_BASED' | string;
  headline: string;
  narrative: string;
  drills: string[];
  generatedAt: string | null;
  week: CoachWeekComparison | null;
}

export interface CoachFollowUp {
  question: string;
  answer: string;
  source: 'AI' | 'RULE_BASED' | string;
  topics: string[];
}

export interface CoachInsights {
  accounts: string[];
  generatedAt: string | null;
  date: string;
  games: number;
  flaggedMoves: number;
  minRating: number | null;
  maxRating: number | null;
  daily: CoachDailySummary | null;
  radar: CoachRadarMetric[];
  openings: CoachOpeningInsight[];
  moveNumbers: CoachCount[];
  phases: CoachPhaseInsight[];
  pieces: CoachCount[];
  squares: CoachCount[];
  patterns: CoachCount[];
  trend: CoachTrendPoint[];
  baselineRadar: CoachRadarMetric[];
  trendDays: number;
  repertoire: CoachOpeningReport[];
  sessions: CoachSessionReport | null;
}

export interface PracticePlayedMove {
  ply: number;
  moveNumber: number;
  color: 'WHITE' | 'BLACK';
  uci: string;
  classification: MoveClassification | null;
  centipawnLoss: number | null;
  bestMove: string | null;
  comment: string;
}

export interface PracticeGame {
  id: string;
  fen: string;
  playerColor: 'WHITE' | 'BLACK';
  turn: 'WHITE' | 'BLACK';
  rating: number;
  status: 'ACTIVE' | 'CHECKMATE' | 'DRAW' | 'RESIGNED';
  result: 'WHITE_WINS' | 'BLACK_WINS' | 'DRAW' | null;
  message: string | null;
  moves: PracticePlayedMove[];
}
