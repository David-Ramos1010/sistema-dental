package com.davidramos1010.sistema_dental.service;

import com.davidramos1010.sistema_dental.dto.LoginRequest;
import com.davidramos1010.sistema_dental.dto.LoginResponse;
import com.davidramos1010.sistema_dental.dto.RegistroRequest;
import com.davidramos1010.sistema_dental.dto.UsuarioResponse;
import com.davidramos1010.sistema_dental.entity.Paciente;
import com.davidramos1010.sistema_dental.entity.TokenRevocado;
import com.davidramos1010.sistema_dental.entity.Usuario;
import com.davidramos1010.sistema_dental.exception.ReglaNegocioException;
import com.davidramos1010.sistema_dental.repository.PacienteRepository;
import com.davidramos1010.sistema_dental.repository.RolRepository;
import com.davidramos1010.sistema_dental.repository.TokenRevocadoRepository;
import com.davidramos1010.sistema_dental.repository.UsuarioRepository;
import com.davidramos1010.sistema_dental.security.JwtService;
import io.jsonwebtoken.Claims;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestTemplate;

import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final AuthenticationManager authenticationManager;
    private final UsuarioRepository usuarioRepository;
    private final RolRepository rolRepository;
    private final TokenRevocadoRepository tokenRevocadoRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final PacienteRepository pacienteRepository;

    @Value("${app.google.client-id}")
    private String googleClientId;

    public LoginResponse login(LoginRequest req) {
        authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(req.email(), req.password()));

        Usuario u = usuarioRepository.findByEmail(req.email()).orElseThrow();
        String token = jwtService.generarToken(u.getEmail(), u.getRol().getNombre());

        return new LoginResponse(token, "Bearer", u.getNombre(), u.getEmail(), u.getRol().getNombre());
    }

    @Transactional
    public LoginResponse loginGoogle(String credential) {
        try {
            RestTemplate restTemplate = new RestTemplate();
            String url = "https://oauth2.googleapis.com/tokeninfo?id_token=" + credential;
            @SuppressWarnings("unchecked")
            Map<String, Object> payload = restTemplate.getForObject(url, Map.class);

            if (payload == null || !googleClientId.equals(payload.get("aud"))) {
                throw new ReglaNegocioException("Token de Google inválido");
            }

            String email = ((String) payload.get("email")).trim().toLowerCase();
            String nombre = payload.get("name") != null
                    ? ((String) payload.get("name")).trim()
                    : email.split("@")[0];

            Usuario u = usuarioRepository.findByEmail(email).orElseGet(() -> {
                Usuario nuevo = new Usuario();
                nuevo.setNombre(nombre);
                nuevo.setEmail(email);
                nuevo.setPassword(passwordEncoder.encode(UUID.randomUUID() + "Aa1@"));
                nuevo.setRol(rolRepository.findByNombre("PACIENTE").orElseThrow());
                usuarioRepository.save(nuevo);

                Paciente paciente = new Paciente();
                paciente.setUsuario(nuevo);
                pacienteRepository.save(paciente);

                return nuevo;
            });

            if (Boolean.FALSE.equals(u.getActivo())) {
                throw new ReglaNegocioException("La cuenta está desactivada");
            }

            String token = jwtService.generarToken(u.getEmail(), u.getRol().getNombre());
            return new LoginResponse(token, "Bearer", u.getNombre(), u.getEmail(), u.getRol().getNombre());
        } catch (ReglaNegocioException e) {
            throw e;
        } catch (Exception e) {
            throw new ReglaNegocioException("No se pudo verificar la cuenta de Google");
        }
    }

    @Transactional
    public UsuarioResponse registrar(RegistroRequest req) {
        String email = req.email().trim().toLowerCase();

        if (usuarioRepository.existsByEmail(email)) {
            throw new ReglaNegocioException("El correo ya está registrado");
        }

        Usuario u = new Usuario();
        u.setNombre(req.nombre().trim());
        u.setEmail(email);
        u.setPassword(passwordEncoder.encode(req.password()));
        u.setTelefono(req.telefono());
        u.setRol(rolRepository.findByNombre("PACIENTE").orElseThrow());
        usuarioRepository.save(u);
        Paciente paciente = new Paciente();
        paciente.setUsuario(u);
        pacienteRepository.save(paciente);

        return new UsuarioResponse(u.getId(), u.getNombre(), u.getEmail(), u.getTelefono(), "PACIENTE");
    }

    @Transactional
    public void logout(String authorizationHeader) {
        if (authorizationHeader == null || !authorizationHeader.startsWith("Bearer ")) {
            return;
        }
        String token = authorizationHeader.substring(7);
        if (!jwtService.esValido(token)) {
            return;
        }

        Claims claims = jwtService.extraerClaims(token);
        if (claims.getId() != null && !tokenRevocadoRepository.existsByJti(claims.getId())) {
            TokenRevocado revocado = new TokenRevocado();
            revocado.setJti(claims.getId());
            revocado.setExpiraEn(claims.getExpiration().toInstant());
            tokenRevocadoRepository.save(revocado);
        }
    }
}