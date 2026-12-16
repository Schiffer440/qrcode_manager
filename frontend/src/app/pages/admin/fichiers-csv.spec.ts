import type { EleveImporte } from '../../core/api/models';
import { celluleCsv, csvIdentifiants, csvModeleImport } from './fichiers-csv';
import { genererMotDePasse } from './personne';

describe('Fichiers CSV de l’administration', () => {
  it.each([
    ['=HYPERLINK("http://pirate","clic")', `"'=HYPERLINK(""http://pirate"",""clic"")"`],
    ['+33 6 00', `"'+33 6 00"`],
    ['-2+3', `"'-2+3"`],
    ['@SOMME(A1)', `"'@SOMME(A1)"`],
    ['\tcache', `"'\tcache"`],
    ['  =1+1', `"'  =1+1"`],
    ['＝HYPERLINK("x")', `"'＝HYPERLINK(""x"")"`],
  ])('neutralise la formule « %s » (injection dans le tableur)', (valeur, attendu) => {
    expect(celluleCsv(valeur)).toBe(attendu);
  });

  it('laisse un texte ordinaire intact, guillemets doublés', () => {
    expect(celluleCsv('Dupont "le grand"')).toBe('"Dupont ""le grand"""');
    expect(celluleCsv('Jean-Pierre')).toBe('"Jean-Pierre"');
  });

  it('produit les identifiants pour Excel : BOM, point-virgule, fins de ligne Windows', () => {
    const eleves: EleveImporte[] = [
      {
        id: 1,
        nom: 'Roux',
        prenom: 'Zoé',
        mail: 'zoe@ecole.fr',
        promotion: { id: 2, nom: 'B1 Cyber' },
        motDePasseProvisoire: 'Abcdefgh2345',
      },
    ];

    expect(csvIdentifiants(eleves)).toBe(
      '\uFEFF"nom";"prenom";"mail";"promo";"mot de passe provisoire"\r\n' +
        '"Roux";"Zoé";"zoe@ecole.fr";"B1 Cyber";"Abcdefgh2345"\r\n',
    );
  });

  it('neutralise aussi les formules dans le fichier des identifiants', () => {
    const piege: EleveImporte = {
      id: 1,
      nom: '=HYPERLINK("http://x")',
      prenom: 'Zoé',
      mail: 'zoe@ecole.fr',
      promotion: { id: 2, nom: '@promo' },
      motDePasseProvisoire: 'Abcdefgh2345',
    };

    const csv = csvIdentifiants([piege]);

    expect(csv).toContain(`"'=HYPERLINK(""http://x"")";"Zoé"`);
    expect(csv).toContain(`"'@promo"`);
  });

  it("donne un modèle d'import avec l'en-tête attendu par le back", () => {
    expect(csvModeleImport().split('\r\n')[0]).toBe('\uFEFFnom;prenom;mail');
  });
});

describe('genererMotDePasse', () => {
  it('tire 12 caractères sans caractères ambigus, différents à chaque fois', () => {
    const tirages = Array.from({ length: 50 }, () => genererMotDePasse());

    for (const motDePasse of tirages) expect(motDePasse).toMatch(/^[a-km-zA-HJ-NP-Z2-9]{12}$/);
    expect(new Set(tirages).size).toBe(50);
  });
});
