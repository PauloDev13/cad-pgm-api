package br.gov.rn.natal.cadpgmapi.entity;

import br.gov.rn.natal.cadpgmapi.enums.TipoAtividade;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.SQLDelete;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Set;

@Entity
@Table(name = "servidor")
@Getter @Setter
@NoArgsConstructor @AllArgsConstructor
@Builder
// Substitui o DELETE físico por um UPDATE no banco (Soft Delete).
// (Ajuste pós-refatoração): o soft delete deve marcar o servidor como 'Inativo'
// (comportamento original). O status é resolvido PELO NOME (subquery) usando a
// constante central — sem magic numbers acoplados à ordem do seed (V05).
@SQLDelete(sql = "UPDATE servidor SET excluded = true, status_id = (SELECT id FROM status_servidor WHERE descricao = '" + Status.STATUS_INATIVO + "'), excluded_date = CURRENT_TIMESTAMP WHERE id = ?")
public class Servidor {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(nullable = false, length = 150)
    private String nome;

    @Column(nullable = false, length = 50, unique = true)
    private String matricula;

    @Column(nullable = false, length = 14, unique = true)
    private String cpf;

    @Column(nullable = false)
    private LocalDate dataNascimento;

    @Column(length = 20)
    private String genero;

    @Column(length = 20)
    private String telefone;

    @Column(nullable = false, name = "email_pessoal", length = 100, unique = true)
    private String emailPessoal ;

    @Column(name = "email_institucional", length = 100, unique = true)
    private String emailInstitucional;
    private String endereco;
    private String filiacao;

    @Column(name = "excluded")
    @Builder.Default
    private boolean excluded = false;

    @Column(name = "excluded_date")
    private LocalDateTime excludedDate;

    @Column(name = "data_desligamento")
    private LocalDate dataDesligamento ;

    // Relacionamentos 1:1
    @OneToOne(mappedBy = "servidor", fetch = FetchType.LAZY)
    private Usuario usuario;

    // Relacionamentos N:1
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "cargo_id")
    private Cargo cargo;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "setor_id")
    private Setor setor;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "lotacao_id")
    private Lotacao lotacao;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "status_id")
    private Status status;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "vinculo_id")
    private Vinculo vinculo;

    @Column(name = "photo_path")
    private String photoPath;

    @Enumerated(EnumType.STRING)
    @Column(name = "type_activity", length = 20)
    private TipoAtividade tipoAtividade;

    // Relacionamentos NN mapeando as tabelas associativas do diagrama
    @BatchSize(size = 50)
    @ManyToMany
    @JoinTable(name = "servidor_sistema",
            joinColumns = @JoinColumn(name = "servidor_id"),
            inverseJoinColumns = @JoinColumn(name = "sistema_id"))
    @Builder.Default
    private Set<Sistema> sistemas = new HashSet<>();

    @BatchSize(size = 50)
    @ManyToMany
    @JoinTable(
            name = "servidor_alias",
            joinColumns = @JoinColumn(name = "servidor_id"),
            inverseJoinColumns = @JoinColumn(name = "alias_id")
    )
    @Builder.Default
    private Set<Alias> aliases = new HashSet<>();

    @BatchSize(size = 50)
    @ManyToMany
    @JoinTable(
            name = "servidor_procurador",
            joinColumns = @JoinColumn(name = "servidor_id"),
            inverseJoinColumns = @JoinColumn(name = "procurador_id")
    )
    @Builder.Default
    private Set<Procurador> procuradores = new HashSet<>();

    // O JPA executa isso automaticamente antes de qualquer INSERT ou UPDATE
    // Evita o erro de email institucional duplicado, caso o email não seja informado
    // se o email não for informado, seta nulo para o atributo emailInstitucional
    @PrePersist
    @PreUpdate
    private void preProcess() {
        if (this.emailInstitucional != null && this.emailInstitucional.isBlank()) {
            this.emailInstitucional = null;
        }
    }

    public boolean hasUsuario() {
        return this.usuario != null;
    }
}
