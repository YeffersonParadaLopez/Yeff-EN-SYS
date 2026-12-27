import { useState } from "react";
import type { Prompt } from "./domain";

export function PromptField({
  q,
  value,
  onChange,
  disabled = false,
  focus = false,
}: {
  q: Prompt;
  value: string;
  onChange: (next: string) => void;
  disabled?: boolean;
  focus?: boolean;
}) {
  const options = q.options || [];
  const [tokens, choose] = useState<number[]>([]);
  const name = String(q.id);
  if (["CHOICE", "TRUE_FALSE"].includes(q.type || "") && options.length)
    return (
      <fieldset disabled={disabled} className="choices">
        <legend className="prompt">{q.prompt}</legend>
        {options.map((opt, i) => (
          <label key={i} className="check">
            <input
              name={name}
              type="radio"
              checked={value === opt}
              value={opt}
              required
              onChange={() => onChange(opt)}
            />
            {opt}
          </label>
        ))}
      </fieldset>
    );
  return (
    <div className="field">
      <label htmlFor={"q-" + name}>
        <span className="prompt">{q.prompt}</span>
      </label>
      {q.type === "ORDER" && options.length > 0 && (
        <div className="toolrow">
          {options.map((token, i) => (
            <button
              key={i}
              disabled={disabled || tokens.includes(i)}
              className="secondary"
              type="button"
              onClick={() => {
                choose([...tokens, i]);
                onChange((value + " " + token).trim());
              }}
            >
              {token}
            </button>
          ))}
          <button
            type="button"
            className="plain"
            disabled={disabled}
            onClick={() => {
              choose([]);
              onChange("");
            }}
          >
            Reiniciar orden
          </button>
        </div>
      )}
      {q.type === "OPEN" ? (
        <textarea
          id={"q-" + name}
          name={name}
          value={value}
          maxLength={250}
          disabled={disabled}
          onChange={(e) => onChange(e.target.value)}
          required
          placeholder="Tu respuesta"
        />
      ) : (
        <input
          id={"q-" + name}
          name={name}
          autoFocus={focus}
          required
          pattern=".*\S.*"
          maxLength={250}
          disabled={disabled}
          spellCheck={false}
          autoComplete="off"
          placeholder="Tu respuesta"
          value={value}
          onChange={(e) => {
            choose([]);
            onChange(e.target.value);
          }}
        />
      )}
    </div>
  );
}
