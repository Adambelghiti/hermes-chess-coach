import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';

@Injectable({ providedIn: 'root' })
export class CoachApiService {

    private http= inject(HttpClient);
    private baseUrl= '/api';

    checkStatus(token: string): Observable<any>{
        return this.http.get(`${this.baseUrl}/coach/status`, {
            headers: { Authorization : `Bearer ${token}`}
        });
    }
}