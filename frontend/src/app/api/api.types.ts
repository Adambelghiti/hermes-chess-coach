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
