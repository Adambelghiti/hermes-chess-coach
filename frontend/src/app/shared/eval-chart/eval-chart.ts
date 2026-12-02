import { Component, input, computed } from '@angular/core';
import { AnalyzedMove } from '../../api/api.types';

@Component({
  selector: 'app-eval-chart',
  standalone: true,
  templateUrl: './eval-chart.html',
  styleUrl: './eval-chart.scss'
})
export class EvalChartComponent {
  moves= input<AnalyzedMove[]>([]);

  charData= computed(() => {
    const data=[50];

    for(const m of this.moves()){
      if(m.analysis && m.analysis.beforeEvaluation !== null){
        let evalScore = m.analysis.beforeEvaluation;

        if(m.move.color === 'BLACK'){
          evalScore= -evalScore;
        }

        let percentage = 50+ (evalScore/10);
        percentage= Math.max(0, Math.min(100, percentage));
        data.push(data[data.length-1]);
      }else{
        data.push(data[data.length -1]);
      }
    }
    return data;
  });

  svgPath= computed(() => {
    const data= this.charData();
    if(data.length === 0) return '';
    
    const width= 100;
    const height= 100;
    const step= width / (data.length -1);

    return data.map((val,i) => {
      const x= i*step;

      const y= height - val;
      return `${ i === 0 ? 'M': 'L'} ${x} ${y}`;
    }).join(' ');
  });
}
