import { Component } from '@angular/core';
import { RouterOutlet } from '@angular/router';

/** Coquille de l'application : chaque page gère son propre en-tête. */
@Component({
  imports: [RouterOutlet],
  selector: 'app-root',
  templateUrl: './app.html',
})
export class App {}
