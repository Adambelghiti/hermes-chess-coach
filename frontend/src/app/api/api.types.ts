export interface JobResponse{
    jobId: string;
}

export interface JobStatusResponse{
    state: 'QUEUED' | 'RUNNING' | 'SUCCEEDED' | 'FAILED' | 'CANCELLED' | 'TIMED_OUT';
}

export interface ReviewResult{
    positions: string[];
    moves: any[];
    statistics: any;
}