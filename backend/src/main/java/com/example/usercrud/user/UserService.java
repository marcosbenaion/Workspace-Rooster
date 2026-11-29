package com.example.usercrud.user;

import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class UserService {

	private final UserRepository users;

	public UserService(UserRepository users) {
		this.users = users;
	}

	@Transactional(readOnly = true)
	public List<UserDto> listAll() {
		return users.findAllByOrderByIdAsc().stream().map(UserDto::of).toList();
	}

	@Transactional(readOnly = true)
	public UserDto findOne(Long id) {
		return UserDto.of(requireUser(id));
	}

	public UserDto create(UserInput input) {
		String trimmedName = input.name().trim();
		String normalizedEmail = canonicalEmail(input.email());

		if (users.existsByEmailIgnoreCase(normalizedEmail)) {
			throw new EmailConflictException(normalizedEmail);
		}

		User saved = users.save(new User(trimmedName, normalizedEmail, input.role()));
		return UserDto.of(saved);
	}

	public UserDto update(Long id, UserInput input) {
		User target = requireUser(id);
		String trimmedName = input.name().trim();
		String normalizedEmail = canonicalEmail(input.email());

		if (users.existsByEmailIgnoreCaseAndIdNot(normalizedEmail, id)) {
			throw new EmailConflictException(normalizedEmail);
		}

		target.setName(trimmedName);
		target.setEmail(normalizedEmail);
		target.setRole(input.role());
		return UserDto.of(users.save(target));
	}

	public void hardDelete(Long id) {
		User target = requireUser(id);
		users.delete(target);
		users.flush();
	}

	private User requireUser(Long id) {
		return users.findById(id).orElseThrow(() -> new UserNotFoundException(id));
	}

	private String canonicalEmail(String rawEmail) {
		return rawEmail.trim().toLowerCase(Locale.ROOT);
	}
}
