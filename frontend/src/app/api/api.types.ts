export interface ReviewJobResponse {
    id: string;
}

export interface JobStatusResponse{
    state: 'QUEUED' | 'RUNNING' | 'SUCCEEDED' | 'FAILED' | 'CANCELLED' | 'TIMED_OUT';
}

export interface ReviewResult{
    moveCount: number;
    positions: string[];
    moves: any[];
    statistics: any;
}