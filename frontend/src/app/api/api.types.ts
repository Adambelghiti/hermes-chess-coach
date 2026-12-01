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

/** Error envelope returned by the backend for both HTTP failures and failed jobs. */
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

export interface ReviewResult {
    moveCount: number;
    positions: string[];
    moves: any[];
    statistics: any;
}
