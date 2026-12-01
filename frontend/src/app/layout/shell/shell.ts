import { Component } from '@angular/core';
import { RouterOutlet, RouterLink } from '@angular/router'; 

@Component({
  selector: 'app-shell',
  imports: [RouterOutlet, RouterLink],
  templateUrl: './shell.html',
  styleUrl: './shell.scss'
})
export class ShellComponent {}