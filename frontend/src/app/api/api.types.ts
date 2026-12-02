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

export interface ReviewJobResponse {
    id: string;
    state: ReviewJobState;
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

export interface JobStatusResponse {
    id: string;
    state: ReviewJobState;
    error?: ReviewError | null;
}

export interface MoveAnalysis {
    bestMove: string;
    beforeEvaluation: number | null;
    afterEvaluation: number | null;
    centipawnLoss: number | null;
    classification: 'BRILLIANT' | 'BEST' | 'EXCELLENT' | 'GOOD' | 'INACCURACY' | 'MISTAKE' | 'BLUNDER' | 'BOOK' | null;
}

export interface AnalyzedMove {
  move: {
    ply: number;
    moveNumber: number;
    color: 'WHITE' | 'BLACK';
    san: string;
    uci: string;
    beforeFen: string;
    afterFen: string;
  };
  analysis: MoveAnalysis | null;
}

export interface PlayerStatistics {
  color: 'WHITE' | 'BLACK';
  playerName: string;
  moveCount: number;
  averageCentipawnLoss: number | null;
  classificationCounts: Record<string, number>;
}

export interface ReviewResult {
  moveCount: number;
  positions: string[];
  moves: AnalyzedMove[];
  statistics: {
    white: PlayerStatistics;
    black: PlayerStatistics;
  };
}
